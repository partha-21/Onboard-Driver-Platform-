# High-Level Design

## 1. Scope

In scope: registration, profile and KYC, documents, vehicles, verification, admin review, activation, notifications, audit.
Out of scope: ride matching, payments and payouts, a real KYC vendor, mobile UI, authentication provider.

## 2. Components

```mermaid
flowchart LR
    App[Driver app] --> GW[API gateway<br/>auth, rate limit]
    Admin[Admin console] --> GW
    GW --> ONB[Onboarding service<br/>this module]
    ONB --> DB[(PostgreSQL)]
    ONB --> OBJ[(Object storage<br/>documents)]
    ONB -->|BackgroundCheckPort| VEN[Verification vendor]
    ONB -->|AiAssistantPort| LLM[Language model API<br/>optional, advisory]
    ONB -->|EventPublisher| BUS[[Message broker]]
    BUS --> NOTIF[Notification service<br/>SMS, email, push]
    BUS --> DISP[Dispatch / ride service<br/>listens for ACTIVE]
    BUS --> ANA[Analytics<br/>funnel metrics]
```

This repo implements the Onboarding service as a **modular monolith** with ports for everything on the right-hand side.
Each box can become a separate service by replacing one adapter, without touching the domain.

## 3. Data flow

1. Driver registers; the gateway has already verified the phone OTP.
2. The app uploads files straight to object storage using pre-signed URLs, then calls the API with the `fileRef`.
3. On submit, the service validates the application, calls the verification vendor and stores the outcome.
4. Admins work a queue of `UNDER_REVIEW` applications and approve, reject or ask for more information.
5. Every status change is persisted with an audit entry and emitted as an event; notifications and analytics consume it.
6. `ACTIVE` is the signal the dispatch service uses to start offering rides.

## 4. Failure handling

| Failure | Behaviour |
|---|---|
| Vendor slow or down | Adapter timeout, bounded retry and circuit breaker. After that the application goes to **manual review** with a note. |
| Vendor flags a driver | Also manual review; never auto-rejected. |
| Notification fails | Logged and swallowed; the status change already committed. Retried via an outbox in the production design. |
| Two admins act at once | Optimistic lock: the second write returns `409` and must reload. |
| Duplicate submit or approval | Illegal transition, `409`, no duplicate events. |
| Driver retries an upload | A new version is created; earlier versions are kept as `SUPERSEDED`. |

## 5. Security

* Authentication at the gateway (JWT); roles `DRIVER` and `ADMIN`. The driver can only access their own `{id}`; admin routes require `ADMIN`.
* PII (licence, ID numbers): masked in responses and logs, encrypted at rest in the production schema.
* Documents: private bucket, short-lived pre-signed URLs for upload and for admin viewing.
* Input is validated at two levels (Bean Validation and domain rules). Errors return RFC 7807 bodies with no internals.
* Every admin action records `actor`, `reason` and a timestamp.

## 6. Scaling

* The service is stateless apart from the database, so it scales horizontally.
* Reads dominate (status polling): add a cache or read replica for `onboarding-status`.
* Admin queue: index on `status`. Uploads bypass the service entirely (direct to object storage).
* Event consumers scale independently of the onboarding API.

## 7. Trade-offs

| Decision | Chosen | Alternative | Reason |
|---|---|---|---|
| Deployment | Modular monolith | Microservices | Simpler to run and test at this stage; ports keep the split cheap later. |
| Verification | Synchronous call inside submit, with fallback | Async job + webhook | Simpler flow for the mock. At real volumes or latency, move to async and a `POST /webhooks/verification` callback. |
| Events | In-process | Broker + outbox | Good enough here; outbox is the next step for cross-service reliability. |
| Review | Human decides on every application | Auto-approve on clean check | Safer for a safety-critical domain; can be relaxed per city later. |
| Persistence | In-memory by default, PostgreSQL via profile | Always a database | Zero-setup local runs and fast tests; the same port and contract serve both. |
| AI scope | Model words things; rules decide | Let the model score or decide | Auditable, testable, works offline, and a model outage cannot block onboarding. |
| AI vendor call | Synchronous with 8 s timeout, one retry, circuit breaker | Async job | Used on admin/driver clicks where a fast fallback beats waiting; revisit if prompts grow. |

## 8. Observability (planned)

Structured logs with correlation IDs, metrics per stage (registered, profile, submitted, approved, active) for funnel
drop-off, and alerts on vendor error rate and review-queue age.

## 9. AI assistance and data protection

* Two features: an admin **review brief** (risk score, recommendation, checklist, summary, drafted driver message) and a **driver copilot** for questions about the driver's own application.
* The model is an optional enhancement behind a port. With it off or failing, both features still work from rules and templates.
* **Data minimisation:** only first name, city, masked licence, statuses and document states are sent to the model. Contact details, full names and storage paths never leave the service.
* **Abuse and cost control:** per-driver rate limit, input length cap, output token cap, circuit breaker on the vendor.
* **Human in the loop:** the assistant cannot approve, reject, suspend or message anyone. An admin reads the brief, edits the draft and presses the action buttons.

## 10. Scheduled operations

A daily expiry scan suspends drivers with expired documents and sends reminders before expiry. In a multi-instance
deployment it needs a distributed lock (or a single scheduler instance) so it does not run twice; the work itself is
safe to repeat because suspension is a version-checked state change and reminders only fire on fixed days-left marks.
