# Driver Onboarding Module

## Summary

Driver onboarding and operations platform for a ride-management service. It provides database-backed Sign In / Sign Up authentication (`DRIVER` and `ADMIN` roles), a multi-step driver onboarding workflow (registration, profile & licence KYC, multipart document file uploads, vehicle registration, and automated background checks), an admin review queue with AI-assisted risk briefs and drafted driver messages, daily document expiry monitoring, and onboarding funnel metrics.

## Tech & Tools Used

- **Language & Runtime:** Java 17
- **Backend Framework:** Spring Boot 3.3.5 (Spring Web, Spring Validation, Spring Actuator, Spring JDBC / HikariCP, Spring Scheduling)
- **Databases & Migrations:** H2 Database (`2.2.224`, file-backed default for auth & sessions), PostgreSQL 16 (optional `postgres` profile), Flyway
- **Security & Auth:** Salted `PBKDF2WithHmacSHA256` password hashing, Bearer session tokens, AES-GCM field encryption (for `postgres` licence storage)
- **AI Integration:** OpenAI-compatible Chat Completions client (Requesty router `https://router.requesty.ai/v1`), Anthropic Claude Messages client, deterministic rule-based fallback, circuit breaker, prompt sanitizer, fixed-window rate limiter
- **Storage:** Local multipart document upload storage (`./data/uploads`) for PDF, PNG, JPG, JPEG, and WEBP files
- **Frontend:** Vanilla HTML5, CSS3, and JavaScript (`login.html`, `index.html`, `ai-assistant.html`)
- **Build, Test & Containers:** Maven, JUnit 5, Spring MockMvc, Docker & Docker Compose

## Usage

### Run Tests & Build

```bash
mvn test
mvn package -DskipTests
```

### Run Locally (Default H2 Auth + In-Memory Driver Store)

```bash
mvn spring-boot:run
# or after packaging:
java -jar target/driver-onboarding-1.0.0.jar
```

- **Sign In / Sign Up:** <http://localhost:8080/login.html>
- **Operations & Driver Dashboard:** <http://localhost:8080/>
- **Standalone AI Console:** <http://localhost:8080/ai-assistant.html>
- **Health Check:** <http://localhost:8080/actuator/health>

### Run with PostgreSQL & Docker Compose

```bash
export ONBOARDING_PII_KEY=$(openssl rand -base64 32)
docker compose up --build
```

Or run directly with the `postgres` profile (`DB_URL`, `DB_USER`, `DB_PASSWORD`, `ONBOARDING_PII_KEY`):

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=postgres
```

### Configuration Environment Variables

| Variable | Default / Purpose |
|---|---|
| `ONBOARDING_AI_PROVIDER` | `none` (`none`, `requesty`, `openai`, or `claude`) |
| `ONBOARDING_AI_BASE_URL` | `https://router.requesty.ai/v1` |
| `ONBOARDING_AI_MODEL` | `openai/gpt-4o-mini` |
| `ONBOARDING_AI_API_KEY` | API key for Requesty / Claude |
| `ONBOARDING_AUTH_DB_URL` | `jdbc:h2:file:./data/auth;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE` |
| `ONBOARDING_UPLOAD_DIR` | `./data/uploads` |
| `ONBOARDING_PII_KEY` | 32-byte Base64 AES key (required for `postgres` profile) |

### Main API Endpoints

- **Auth:** `POST /api/v1/auth/signup`, `POST /api/v1/auth/login`, `GET /api/v1/auth/me`, `POST /api/v1/auth/logout`
- **Driver Flow:** `POST /api/v1/drivers`, `PUT /api/v1/drivers/{id}/profile`, `POST /api/v1/drivers/{id}/documents/upload` (multipart file), `POST /api/v1/drivers/{id}/documents` (JSON `fileRef`), `GET /api/v1/drivers/{id}/files/{filename}`, `POST /api/v1/drivers/{id}/vehicles`, `POST /api/v1/drivers/{id}/submit`, `GET /api/v1/drivers/{id}/onboarding-status`, `POST /api/v1/drivers/{id}/assistant`
- **Admin & Ops (`X-Admin-Id` header):** `GET /api/v1/admin/applications?status=...`, `GET /api/v1/admin/applications/all`, `POST /api/v1/admin/applications/{id}/approve|reject|request-info|activate|suspend|reinstate|deactivate`, `GET /api/v1/admin/applications/{id}/ai-brief`, `POST /api/v1/admin/applications/{id}/ai-draft`, `GET /api/v1/admin/metrics/funnel`, `POST /api/v1/admin/maintenance/expiry-scan`
