# Low-Level Design

## 1. Class diagram

```mermaid
classDiagram
    class Driver {
        -UUID id
        -String phone
        -String email
        -String licenceNumber
        -OnboardingStatus status
        -long version
        +register()$ Driver
        +completeProfile()
        +addDocument() Document
        +addVehicle() Vehicle
        +missingRequirements() List
        +submit()
        +startReview()
        +approve()
        +reject()
        +requestMoreInfo()
        +activate()
        +suspend()
        +reinstate()
        +deactivate()
        +pullEvents() List
    }
    class OnboardingStatus {
        <<enumeration>>
        +allowedNext() Set
        +canTransitionTo() boolean
        +isEditable() boolean
    }
    class Document { <<record>> type, fileRef, expiryDate, version, status }
    class Vehicle { <<record>> type, registrationNumber, model }
    class StatusHistoryEntry { <<record>> from, to, actor, reason, at }
    class DriverStatusChanged { <<event>> }
    class DocumentRequirementPolicy { <<interface>> }
    class DocumentValidator { <<interface>> }

    Driver "1" *-- "*" Document
    Driver "1" *-- "*" Vehicle
    Driver "1" *-- "*" StatusHistoryEntry
    Driver --> OnboardingStatus
    Driver ..> DriverStatusChanged : raises
    Driver ..> DocumentRequirementPolicy : uses
    DocumentRequirementPolicy <|.. DefaultDocumentRequirementPolicy
    DocumentValidator <|.. ExpiryDocumentValidator
    DocumentValidator <|.. FileRefDocumentValidator

    class OnboardingService
    class DriverRepository { <<port>> }
    class BackgroundCheckPort { <<port>> }
    class NotificationPort { <<port>> }
    class EventPublisher { <<port>> }
    OnboardingService --> DriverRepository
    OnboardingService --> BackgroundCheckPort
    OnboardingService --> EventPublisher
    OnboardingService --> DocumentValidator
    StatusNotifier --> NotificationPort
    DriverRepository <|.. InMemoryDriverRepository
    BackgroundCheckPort <|.. MockBackgroundCheckAdapter
    NotificationPort <|.. LoggingNotificationAdapter
    EventPublisher <|.. SpringEventPublisher
```

## 2. State machine

```mermaid
stateDiagram-v2
    [*] --> REGISTERED
    REGISTERED --> PROFILE_COMPLETED : complete profile
    PROFILE_COMPLETED --> DOCUMENTS_SUBMITTED : submit (all requirements met)
    DOCUMENTS_SUBMITTED --> UNDER_REVIEW : automated checks done
    UNDER_REVIEW --> APPROVED : admin approves
    UNDER_REVIEW --> REJECTED : admin rejects (reason)
    UNDER_REVIEW --> MORE_INFO_REQUIRED : admin asks for more
    REJECTED --> DOCUMENTS_SUBMITTED : driver fixes and resubmits
    MORE_INFO_REQUIRED --> DOCUMENTS_SUBMITTED : driver fixes and resubmits
    APPROVED --> ACTIVE : activate
    ACTIVE --> SUSPENDED : suspend
    SUSPENDED --> ACTIVE : reinstate
    ACTIVE --> DEACTIVATED
    SUSPENDED --> DEACTIVATED
    DEACTIVATED --> [*]
```

The transition table lives in `OnboardingStatus.allowedNext()`. `Driver.transition()` is the only method that changes
`status`; it checks the table, appends a `StatusHistoryEntry` and raises a `DriverStatusChanged` event.
Profile, documents and vehicles can be edited only in `PROFILE_COMPLETED`, `MORE_INFO_REQUIRED` and `REJECTED`
(`isEditable()`), so an application is frozen while it is under review.

## 3. Sequence: register to active

```mermaid
sequenceDiagram
    actor D as Driver
    actor A as Admin
    participant API as REST layer
    participant S as OnboardingService
    participant R as DriverRepository
    participant B as BackgroundCheckPort
    participant E as EventPublisher
    participant N as StatusNotifier

    D->>API: POST /drivers
    API->>S: register
    S->>R: save (unique phone/email)
    S->>E: DriverStatusChanged(REGISTERED)
    D->>API: profile, documents, vehicles
    D->>API: POST /submit
    API->>S: submit
    S->>S: Driver.submit (checks all requirements)
    S->>B: check(licence)
    B-->>S: CLEAR / FLAGGED / UNAVAILABLE / exception
    S->>S: Driver.startReview (note any flag or outage)
    S->>R: save (optimistic version check)
    S->>E: events (SUBMITTED, UNDER_REVIEW)
    E->>N: notify driver
    A->>API: POST /admin/.../approve
    API->>S: approve
    S->>R: save
    S->>E: DriverStatusChanged(APPROVED)
    A->>API: POST /admin/.../activate
    S->>E: DriverStatusChanged(ACTIVE)
```

## 4. Design patterns and why

| Pattern | Where | Why |
|---|---|---|
| State (transition table) | `OnboardingStatus` | One place decides legal moves; illegal ones cannot happen. |
| Strategy | `DocumentRequirementPolicy`, `DocumentValidator` | New city rules, document types or validations need no change to `Driver` or the service. |
| Ports and adapters | repository, background check, notification, events | Domain and use cases stay framework-free and testable; vendors are swappable. |
| Domain events | `DriverStatusChanged` | Notifications and audit are decoupled from the transition logic. |
| Aggregate root | `Driver` | All invariants for documents, vehicles and status are enforced in one place. |
| Optimistic locking | `Driver.version` + repository | Two admins acting at once: the second save fails with a `409`. |

## 5. Key decisions

* **Third-party signals never auto-reject.** A flagged check or a vendor outage sends the application to manual review
  with a note, so a bad vendor response cannot permanently block a driver and humans make the final call.
* **Atomic submit:** submission and the automated-check outcome are saved in one write, so the driver never sits in a half-finished state.
* **Events are published only after a successful save,** so a failed or conflicted write emits nothing.
* **Notification failure is swallowed** (logged) because the business change has already committed.
* **Re-upload = new version.** Old versions are `SUPERSEDED`, never deleted, which keeps the audit trail intact.
* **PII:** the licence number is masked in all API responses; full values are never logged.

## 6. Proposed relational schema (for the PostgreSQL adapter)

```mermaid
erDiagram
    DRIVER ||--o{ DOCUMENT : has
    DRIVER ||--o{ VEHICLE : owns
    DRIVER ||--o{ STATUS_HISTORY : audited_by
    DRIVER {
        uuid id PK
        varchar phone UK
        varchar email UK
        varchar full_name
        varchar city
        varchar licence_number "encrypted at rest"
        date licence_expiry
        varchar status
        bigint version "optimistic lock"
        timestamptz created_at
    }
    DOCUMENT {
        uuid id PK
        uuid driver_id FK
        varchar type
        varchar file_ref
        date expiry_date
        int version
        varchar status
    }
    VEHICLE {
        uuid id PK
        uuid driver_id FK
        varchar type
        varchar registration_number UK
        varchar model
    }
    STATUS_HISTORY {
        bigint id PK
        uuid driver_id FK
        varchar from_status
        varchar to_status
        varchar actor
        text reason
        timestamptz at
    }
```

## 7. Test strategy

| Level | What it proves |
|---|---|
| `OnboardingStatusTest` | Transition table: legal moves, no skipping, terminal state, no self-loops. |
| `DriverTest` | Aggregate rules: validation, versioned documents, submission blockers (missing, expired, rejected), double approval, locking while under review, suspend and reinstate, events, snapshot copies. |
| `ValidatorsTest` | Format rules and normalisation. |
| `OnboardingServiceTest` | Use cases with fakes: duplicates, background-check outcomes (clear, flagged, outage, exception), end-to-end flow, rejection and resubmission, event ordering, notifier. |
| `InMemoryDriverRepositoryTest` | Optimistic locking, uniqueness, snapshot isolation. |
| `DriverOnboardingApiTest` | HTTP flow and error mapping (Spring `MockMvc`). |

## 8. AI assistance

```mermaid
flowchart LR
    A[Admin: ai-brief / ai-draft] --> RS[ReviewAssistantService]
    D[Driver: assistant] --> CP[DriverCopilotService]
    RS --> RA[RiskAssessor<br/>deterministic rules]
    RS --> PORT{{AiAssistantPort}}
    CP --> PORT
    CP --> OS[OnboardingService.getSummary]
    PORT --> NOOP[NoopAiAdapter<br/>default]
    PORT --> CL[ClaudeAiAdapter<br/>timeout, 1 retry, circuit breaker]
    RS -. fallback .-> TPL[Templates]
    CP -. fallback .-> INT[Keyword intents]
```

| Concern | Decision |
|---|---|
| Authority | Read-only. No AI method calls anything that changes a driver. Recommendations are advisory and the brief says so. |
| Explainability | Risk score = sum of named factors (`BACKGROUND_FLAGGED` 50, licence expiry 15/30/40, expiring documents 10 each up to 20, resubmissions 5/15, repeated uploads 10), capped at 100. HIGH (>= 50) or any flag escalates; MEDIUM (>= 25) asks for more info; LOW recommends approval. |
| Privacy | Prompts carry first name, city, masked licence, statuses and document states only. No phone, email, full name, file references. |
| Prompt injection | Untrusted fields pass through `PromptSanitizer.clean` (single line, no control or markup characters, length-capped); system prompts say the facts are data, not instructions; the model cannot call tools. |
| Output safety | `cleanOutput` rejects blank text, strips code fences and control characters, caps length. Approval messages use fixed wording and never call the model. |
| Failure | Any exception, timeout, non-200, empty body or open circuit returns empty and the caller uses its template or keyword answer. The response field `generatedBy` is `rules` or `ai`. |
| Cost and abuse | Copilot is limited to 10 questions per minute per driver (`FixedWindowRateLimiter`, 429 beyond that); questions are capped at 300 characters; max 400 output tokens. |
| Observability | The adapter logs status codes and exception types only, never prompts or responses. |

## 9. Operations

* **Expiry scan** (`DocumentExpiryService`, daily 02:00 IST, also `POST /admin/maintenance/expiry-scan`): for each ACTIVE driver, any expired document or licence suspends them (actor `SYSTEM`, reason `Expired: ...`, normal status event so the driver is notified); otherwise reminders go out when 30, 14, 7, 3 or 1 days remain, so no per-driver "already warned" state is needed. A failure on one driver is logged and retried next run. ACTIVE and SUSPENDED drivers may upload renewed documents (new version, `PENDING`); an admin then reinstates.
* **Funnel metrics** (`FunnelMetricsService`): derived from each driver's audit history: stage counts, activation rate (ever ACTIVE / all), resubmission rate, mean hours from submission to first decision, applications under review longer than 48 hours.

## 10. Persistence (PostgreSQL profile)

* `JdbcDriverRepository` implements the same `DriverRepository` port as the in-memory adapter and passes the same contract: version-checked updates (`UPDATE ... WHERE id = ? AND version = ?`, zero rows means `ConcurrentUpdateException`), uniqueness from `UNIQUE` constraints on phone, email and vehicle registration (mapped to `ConflictException`), one transaction per save.
* `status_history` is append-only: `(driver_id, seq)` is the primary key and inserts use `ON CONFLICT DO NOTHING`, so re-saving never rewrites the audit trail.
* The licence number is encrypted with AES-GCM (random IV per value, key from `ONBOARDING_PII_KEY`) before it reaches SQL; the app refuses to start in this profile without a valid key.
* Schema and migrations: `src/main/resources/db/migration/V1__init.sql` (Flyway).

## 11. Additional tests

| Test | What it proves |
|---|---|
| `RiskAssessorTest` | Every rule and tier, the licence document is not double-counted, score cap, recommendation mapping. |
| `ReviewAssistantServiceTest` | Fallback when the model is off, fails, returns blank or oversized text; prompt contains no personal data; injection text cannot add lines; the model cannot change the risk result; drafting rules. |
| `DriverCopilotServiceTest` | Each intent, validation, rate limiting and window reset, grounding and PII-free prompt, fallback on failure. |
| `DocumentExpiryServiceTest` | Warning marks, suspension with audit trail and event, only ACTIVE drivers scanned, renewal and reinstatement, one failing driver does not stop the scan. |
| `FunnelMetricsServiceTest` | Counts, rates, decision time, stuck applications, empty system. |
| `CircuitBreakerTest`, `AesGcmFieldEncryptorTest` | Open, half-open and close transitions; encryption round trip, random IV, tamper and wrong-key rejection. |
| `DriverOnboardingApiTest` | HTTP-level checks for the new endpoints and their admin-only protection. |
