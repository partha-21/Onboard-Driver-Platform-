# Upgrade notes

This version builds on the first delivery. **API compatibility:** every existing endpoint and response field is
unchanged; `OnboardingSummary` gained one field (`alerts`) and new endpoints were added, so an existing frontend
keeps working.

## New
* PostgreSQL persistence (profile `postgres`) with Flyway, optimistic locking, append-only audit table, encrypted licence number.
* AI review assistant, drafted driver messages, driver copilot (advisory, rule-based by default, optional Claude API).
* Document-expiry job (suspend on expiry, reminders before), renewals for ACTIVE/SUSPENDED drivers.
* Funnel metrics endpoint, request-ID tracing, circuit breaker, rate limiting.
* `static/ai-assistant.html` - a standalone console for the new features.

## Changed files (merge these into an existing copy)
`pom.xml`, `Dockerfile`, `README.md`, `docs/*`, `application.yml`, `AppConfig`, `Driver`, `OnboardingService`,
`OnboardingSummary`, `DriverRepository` (+`findAll`), `InMemoryDriverRepository`, `DriverController`
(+copilot), `AdminController` (helper made package-private), `GlobalExceptionHandler` (429, requestId),
`Requests`, `BackgroundCheck` recording in `submit`.

## Added files
Everything under `application/ai/`, `DocumentExpiryService`, `FunnelMetricsService`, `ExpiryScanResult`, `FunnelReport`,
`domain/CheckOutcome`, `domain/ExpiryAlert`, `infrastructure/{JdbcDriverRepository, ClaudeAiAdapter, NoopAiAdapter,
CircuitBreaker, AesGcmFieldEncryptor, FieldEncryptor, ExpiryScanScheduler}`, `config/PostgresConfig`,
`web/{AdminInsightsController, CorrelationIdFilter, MissingAdminException}`, `db/migration/V1__init.sql`,
`application-postgres.yml`, `docker-compose.yml`, `static/ai-assistant.html`, and the matching tests.

## Frontend
Your existing UI files are not part of this zip. To expose the new features there, call the endpoints listed in the
README, or link to `/ai-assistant.html` from the sidebar. Suggested hooks: show `alerts` on the driver Inspector,
show the brief next to Approve/Reject in the Review Queue, and use `/metrics/funnel` for the Overview counters.
