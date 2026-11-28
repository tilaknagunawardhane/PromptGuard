# PromptGuard 🛡️

**A privacy firewall between employees and AI tools.**
PromptGuard sits between your company and AI providers (OpenAI, Claude, Gemini). It masks sensitive data before it leaves the company, restores it in the AI's answer, enforces budgets, and keeps a full audit trail. It's a drop-in replacement for the OpenAI API.

> Status: **Phase 5 done**: prompt-injection blocking, response scanning, provider failover with circuit breakers, and a Redis cache / shared rate limits. See [PLAN.md](PLAN.md) for all phases.

## How it works
```
Employee:  "Reply to john@acme.com (+1 555 123 4567)"
   ↓  POST /v1/chat/completions   (any OpenAI client, only the base URL changes)
PromptGuard → AI sees:  "Reply to <EMAIL_1> (<PHONE_1>)"      (card numbers / API keys → blocked)
   ↓
Employee gets the AI's answer with the real values restored. Every request is audited (masked).
```

---

## Tech stack
Java 21 · Spring Boot 3.5 · Spring Security · Spring Data JPA (Hibernate) · PostgreSQL 16 · Redis 7 · Resilience4j · Flyway · JUnit 5 + Mockito · Docker

## Run it (only Docker needed)

**First time:** copy `.env.example` to `.env` and set your own admin key (see the comment inside).

```bash
docker compose up --build -d     # build + start app and database
docker compose logs -f app       # watch the logs (Ctrl+C to stop watching)
docker compose run --rm tests    # run all tests
docker compose down              # stop (data is kept)
docker compose down -v           # stop and delete the database data
```

App: http://localhost:8080 · Health (public): http://localhost:8080/actuator/health

## Authentication
Every API call needs an API key:
```
Authorization: Bearer pg_xxxxxxxx
```
- The **first admin** (`admin@promptguard.local`) uses the key from `BOOTSTRAP_ADMIN_API_KEY` in `.env`. If that's empty, a random key is printed once in the log on first startup.
- Admins create other users with `POST /api/v1/users`. The response contains the new user's key, **shown only once**.

**Lost the admin key?** Delete the bootstrap admin and restart. It is recreated with the key from `.env`:
```powershell
docker exec promptguard-db psql -U promptguard -d promptguard -c "DELETE FROM app_users WHERE email = 'admin@promptguard.local';"
```
```powershell
docker compose restart app
```

## Try the API (PowerShell)

```powershell
$key = (Select-String -Path .env -Pattern 'pg_[A-Za-z0-9_-]+').Matches[0].Value
$h = @{ Authorization = "Bearer $key" }

# who am I?
Invoke-RestMethod http://localhost:8080/api/v1/me -Headers $h

# the gateway: an OpenAI-style chat request (mock AI echoes your message back, restored)
Invoke-WebRequest -Method Post -Uri http://localhost:8080/v1/chat/completions -Headers $h -ContentType 'application/json' -Body '{"messages":[{"role":"user","content":"Write a reply to john@acme.com"}]}' | Select-Object StatusCode, Headers, Content

# see what the AI actually received (masked) in the audit log
Invoke-RestMethod "http://localhost:8080/api/v1/audit-logs?size=5" -Headers $h | ConvertTo-Json -Depth 5

# test detection only, without calling any AI
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/v1/scan -Headers $h -ContentType 'application/json' -Body '{"text":"Email john@acme.com, card 4111 1111 1111 1111"}' | ConvertTo-Json -Depth 5

# create a team, then an employee in it (response shows the employee's key once)
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/v1/teams -Headers $h -ContentType 'application/json' -Body '{"name":"Engineering","monthlyBudgetUsd":500}'
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/v1/users -Headers $h -ContentType 'application/json' -Body '{"email":"amal@acme.com","fullName":"Amal Perera","role":"EMPLOYEE","teamId":1}'
```

## Endpoints

| Method | URL | Who | Result |
|---|---|---|---|
| GET | `/actuator/health` | public | `{"status":"UP"}` |
| POST | `/v1/chat/completions` | any user | **the gateway**: OpenAI format; 400 blocked · 429 rate limit / budget · 502 AI failed |
| GET | `/api/v1/audit-logs?userId&teamId&outcome&decision&from&to&page&size` | COMPLIANCE, ADMIN | audit search (masked prompts) |
| GET | `/api/v1/usage?groupBy=TEAM\|USER\|MODEL&from&to&teamId` | TEAM_ADMIN (own team), COMPLIANCE, ADMIN | usage + cost report |
| GET | `/api/v1/teams/{id}/budget` | TEAM_ADMIN (own team), COMPLIANCE, ADMIN | spent this month vs budget |
| PUT | `/api/v1/teams/{id}/budget` | ADMIN | `{"monthlyBudgetUsd":250}` (0 = unlimited) |
| GET/POST/DELETE | `/api/v1/keywords` | COMPLIANCE, ADMIN | custom sensitive keywords |
| GET | `/api/v1/providers` | ADMIN | routing order + circuit breaker state |

Gateway response headers: `X-PromptGuard-Decision`, `-Detections`, `-Audit-Id`, `-Provider` (openai/mock/cache), `-Cache` (HIT/MISS), `-Response-Redactions`.
| GET | `/api/v1/me` | any user | your profile |
| POST | `/api/v1/scan` | any user | decision (ALLOW/MASK/BLOCK) + masked text |
| GET | `/api/v1/teams`, `/api/v1/teams/{id}` | TEAM_ADMIN, COMPLIANCE, ADMIN | teams |
| POST | `/api/v1/teams` | ADMIN | 201 created |
| GET | `/api/v1/policies` | COMPLIANCE, ADMIN | all rules |
| PUT | `/api/v1/policies/{type}` | COMPLIANCE, ADMIN | update a rule |
| POST | `/api/v1/users` | ADMIN | 201 + API key (once) |
| GET | `/api/v1/users`, `/api/v1/users/{id}` | ADMIN | users |
| POST | `/api/v1/users/{id}/api-key` | ADMIN | rotate key |
| POST | `/api/v1/users/{id}/deactivate` | ADMIN | soft delete |

Errors are always JSON: `400` invalid input · `401` no/invalid key · `403` wrong role · `404` not found · `409` duplicate.

## Learning docs
1. [Java basics for this project](docs/01-java-basics.md)
2. [Architecture: how everything connects](docs/02-architecture.md)
3. [Phase 0 code walkthrough](docs/03-phase0-walkthrough.md)
4. [Phase 1 walkthrough: detection engine](docs/04-phase1-walkthrough.md)
5. [Phase 2 walkthrough: policy engine + security](docs/05-phase2-walkthrough.md)
6. [Phase 3 walkthrough: the gateway](docs/06-phase3-walkthrough.md)
7. [Phase 4 walkthrough: budgets, limits, reports, keywords](docs/07-phase4-walkthrough.md)
8. [Phase 5 walkthrough: injection, response scanning, failover, Redis](docs/08-phase5-walkthrough.md)

## Use real OpenAI
By default a free **mock AI** answers (it echoes your message). For real answers, add to `.env`:
```
AI_ROUTING=openai          # or "openai,mock" = fall back to the mock if OpenAI is down
OPENAI_API_KEY=sk-...
```
Then run `docker compose up -d`. Employees only ever hold their `pg_` key, never the company's OpenAI key.

## Project structure
```
src/main/java/com/promptguard/
├── controller/   HTTP endpoints
├── service/      business logic (teams, users, scan)
├── detection/    detectors, detection + masking engine
├── policy/       policy engine (ALLOW / MASK / BLOCK)
├── gateway/      /v1/chat/completions pipeline, AI providers, cost, audit
├── limits/       rate limiters (in-memory / Redis token bucket), team budgets
├── cache/        response cache (Redis / no-op)
├── sync/         keyword change events + Redis pub/sub
├── config/       shared beans (Clock)
├── security/     API keys, auth filter, access rules, bootstrap admin
├── repository/   database access
├── entity/       database tables as Java classes
├── dto/          JSON request/response shapes
└── exception/    custom exceptions + global error handler
src/main/resources/
├── application.yml
└── db/migration/   Flyway SQL migrations
```
