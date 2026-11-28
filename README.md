# PromptGuard 🛡️

[![CI](https://github.com/tilaknagunawardhane/PromptGuard/actions/workflows/ci.yml/badge.svg)](https://github.com/tilaknagunawardhane/PromptGuard/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-orange)
![Spring Boot 3.5](https://img.shields.io/badge/Spring%20Boot-3.5-brightgreen)

**A privacy firewall between employees and AI tools.**

Companies want their people to use AI, but employees paste customer data, card numbers and API keys into chatbots. PromptGuard sits between the company and AI providers: it **masks sensitive data before the AI sees it and restores it in the answer**, blocks forbidden data and prompt-injection attacks, scans the AI's answers for leaks, controls cost, and keeps a full audit trail. It's a **drop-in replacement for the OpenAI API**: change one URL.

```
Employee:      "Customer Priya (priya@acme.com, +94 77 123 4567) was charged twice. Reply to priya@acme.com"
AI receives:   "Customer Priya (<EMAIL_1>, <PHONE_1>) was charged twice. Reply to <EMAIL_1>"
Employee gets: the AI's answer with priya@acme.com and the phone number restored
Card numbers, API keys, "ignore previous instructions..." → blocked before reaching the AI
```

---

## Features

| | |
|---|---|
| 🔒 **Reversible masking** | Emails, phones, cards (Luhn-checked), API keys, national IDs, custom company keywords → `<EMAIL_1>` tokens, restored in the answer |
| 🚫 **Policy engine** | ALLOW / MASK / BLOCK per data type, editable at runtime by compliance officers |
| 🛡️ **Prompt-injection blocking** | User text is checked; the company's own system prompt is trusted |
| 🔍 **Response scanning** | Data the AI leaks by itself is redacted before the user sees it |
| 🔌 **OpenAI-compatible gateway** | `POST /v1/chat/completions`; any OpenAI SDK works by changing the base URL |
| ♻️ **Failover + circuit breakers** | `AI_ROUTING=openai,mock`; a dead provider is skipped in milliseconds |
| ⚡ **Redis cache** | Keyed by the *masked* prompt: more hits, and no secrets stored |
| 💰 **Cost control** | Monthly team budgets, per-user rate limits (token bucket, shared via Redis) |
| 📊 **Visibility** | Audit log (masked prompts only) with search, usage reports by team / user / model |
| 👥 **Security** | API keys (hashed), roles, deny-by-default access rules, data-level authorization |
| 🖥️ **Admin dashboard** | Email + password login (BCrypt, revocable sessions, brute-force protection); overview, audit log, usage, policies, keywords, users, prompt playground |

## Architecture

```mermaid
flowchart LR
    C[Employee / any OpenAI client] -->|Bearer pg_ key| F[Security filter<br/>API key + roles]
    F --> G[GatewayController<br/>/v1/chat/completions]
    G --> S[GatewayService pipeline]
    S --> L[Limits<br/>rate limit + budget]
    S --> P[ProtectionService<br/>detect → policy → mask]
    S --> CA[(Redis<br/>cache · limits · pub/sub)]
    S --> R[AiRouter<br/>failover + circuit breakers]
    R --> O[OpenAI]
    R --> M[Mock AI]
    S --> RS[Response scan<br/>+ restore tokens]
    S --> A[(PostgreSQL<br/>audit · users · policies)]
```

**Pipeline per request:** rate limit → budget → detect + policy + mask → blocked? → cache or AI (failover) → scan answer → restore → cost → audit → respond.

## Tech stack
Java 21 · Spring Boot 3.5 · Spring Security · Spring Data JPA (Hibernate) · PostgreSQL 16 · Redis 7 · Resilience4j · Flyway · springdoc-openapi · JUnit 5 · Mockito · Testcontainers · Docker · GitHub Actions

---

## Quick start (only Docker needed)

1. Copy `.env.example` to `.env` and set `BOOTSTRAP_ADMIN_API_KEY` (instructions inside).
2. Start everything:
   ```powershell
   docker compose up --build -d
   ```
3. Open the **dashboard**: **http://localhost:8080** → sign in as `admin@promptguard.local` with `BOOTSTRAP_ADMIN_PASSWORD` from `.env`.
4. Watch the 3-minute demo of every feature:
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\scripts\demo.ps1
   ```
5. Explore the API: **http://localhost:8080/swagger-ui.html** → *Authorize* → paste your `pg_` key.

| Command | What it does |
|---|---|
| `docker compose up --build -d` | build + start app, PostgreSQL and Redis |
| `docker compose logs -f app` | follow the app logs |
| `docker compose run --rm tests` | 182 unit tests |
| `docker compose run --rm integration-tests` | unit + 12 integration tests (real PostgreSQL/Redis via Testcontainers) |
| `docker compose down` / `down -v` | stop (keep data) / stop and delete data |

### Use real OpenAI
A free **mock AI** answers by default (it echoes your message, so masking is visible). For real answers, add to `.env`:
```
AI_ROUTING=openai          # or "openai,mock" = fall back to the mock if OpenAI is down
OPENAI_API_KEY=sk-...
```
then `docker compose up -d`. Employees only ever hold their own `pg_` key, never the company's OpenAI key.

### Authentication
- **Tools and scripts:** `Authorization: Bearer pg_...` (API key). The first admin's key is `BOOTSTRAP_ADMIN_API_KEY` in `.env`; admins create users (dashboard *Users* tab or `POST /api/v1/users`), and each new key is shown **once**.
- **Dashboard:** email + password. The first admin's password is `BOOTSTRAP_ADMIN_PASSWORD` in `.env`. Other users set theirs once with their API key: `PUT /api/v1/me/password {"newPassword":"..."}`. Login returns a session token (`pgs_...`, 8 hours) used the same way.

**Lost the admin key?** Delete the bootstrap admin and restart; it's recreated with the key from `.env`:
```powershell
docker exec promptguard-db psql -U promptguard -d promptguard -c "DELETE FROM app_users WHERE email = 'admin@promptguard.local';"
```
```powershell
docker compose restart app
```

---

## API

| Method | URL | Who | Result |
|---|---|---|---|
| GET | `/actuator/health` | public | `{"status":"UP"}` |
| GET | `/swagger-ui.html`, `/v3/api-docs` | public | interactive docs / OpenAPI spec |
| GET | `/` → `/dashboard/` | public (data needs login) | admin dashboard |
| POST | `/api/v1/auth/login`, `/api/v1/auth/logout` | public / logged in | dashboard session (`pgs_` token) |
| PUT | `/api/v1/me/password` | any user | set or change your dashboard password |
| POST | `/v1/chat/completions` | any user | **the gateway** (OpenAI format): 400 blocked · 429 rate limit/budget · 502 all providers failed |
| POST | `/api/v1/scan` | any user | detection + decision without calling an AI |
| GET | `/api/v1/me` | any user | your profile |
| GET | `/api/v1/teams`, `/api/v1/teams/{id}` | TEAM_ADMIN, COMPLIANCE, ADMIN | teams |
| POST | `/api/v1/teams` | ADMIN | create team |
| GET | `/api/v1/teams/{id}/budget` | TEAM_ADMIN (own team), COMPLIANCE, ADMIN | spent this month vs budget |
| PUT | `/api/v1/teams/{id}/budget` | ADMIN | `{"monthlyBudgetUsd":250}` (0 = unlimited) |
| GET / PUT | `/api/v1/policies`, `/api/v1/policies/{type}` | COMPLIANCE, ADMIN | view / change rules |
| GET / POST / DELETE | `/api/v1/keywords` | COMPLIANCE, ADMIN | custom sensitive keywords |
| GET | `/api/v1/audit-logs?userId&teamId&outcome&decision&from&to&page&size` | COMPLIANCE, ADMIN | audit search (masked prompts) |
| GET | `/api/v1/usage?groupBy=TEAM\|USER\|MODEL&from&to&teamId` | TEAM_ADMIN (own team), COMPLIANCE, ADMIN | usage + cost report |
| GET | `/api/v1/providers` | ADMIN | routing order + circuit breaker state |
| POST / GET | `/api/v1/users`, `/api/v1/users/{id}` | ADMIN | create (returns key once) / list / get |
| POST | `/api/v1/users/{id}/api-key`, `/api/v1/users/{id}/deactivate` | ADMIN | rotate key / soft delete |

**Gateway response headers:** `X-PromptGuard-Decision`, `-Detections`, `-Audit-Id`, `-Provider` (openai / mock / cache), `-Cache` (HIT / MISS), `-Response-Redactions`.
**Errors** are JSON: `400` invalid · `401` no/invalid key · `403` wrong role · `404` not found · `409` duplicate · `429` limits. Gateway errors use OpenAI's `{"error":{...}}` format.

---

## Quality
- **213 automated tests:** 197 unit tests (JUnit 5, Mockito, AssertJ, parameterized and concurrency tests, MockMvc web tests) + 16 integration tests booting the whole app against real PostgreSQL and Redis (Testcontainers)
- **CI:** GitHub Actions runs every test and builds the Docker image on each push
- **Schema** versioned with Flyway (5 migrations); Hibernate only validates
- **Layered architecture:** controller → service → repository, DTOs at the edges

## Project structure
```
src/main/java/com/promptguard/
├── gateway/      /v1/chat/completions pipeline, AiRouter, providers, cost, audit
├── detection/    detectors (regex, Luhn, keywords, injection), masking engine
├── policy/       policy engine (ALLOW / MASK / BLOCK)
├── limits/       rate limiters (in-memory / Redis Lua), team budgets
├── cache/        response cache (Redis / no-op)
├── sync/         keyword change events + Redis pub/sub
├── security/     API keys, auth filter, access rules, bootstrap admin
├── controller/   admin REST endpoints
├── service/      business logic (teams, users, usage, keywords, protection)
├── repository/   Spring Data repositories, JPQL, Specifications
├── entity/       JPA entities
├── dto/          request/response records
├── config/       Clock, OpenAPI
└── exception/    custom exceptions + global error handler
src/main/resources/db/migration/   Flyway V1–V5
src/main/resources/static/dashboard/  admin UI (HTML + CSS + plain JavaScript)
src/test/java/.../it/              integration tests (Testcontainers)
scripts/demo.ps1                   live demo
```

## Documentation
- 🎤 **[Interview guide](docs/INTERVIEW.md)**: pitch, demo narration, design decisions, Q&A
- 🗺️ [Project plan](PLAN.md): all phases and what's next
- Learning docs, written while building:
  [Java basics](docs/01-java-basics.md) ·
  [Architecture](docs/02-architecture.md) ·
  [Phase 0](docs/03-phase0-walkthrough.md) ·
  [Phase 1: detection](docs/04-phase1-walkthrough.md) ·
  [Phase 2: policy + security](docs/05-phase2-walkthrough.md) ·
  [Phase 3: gateway](docs/06-phase3-walkthrough.md) ·
  [Phase 4: budgets + reports](docs/07-phase4-walkthrough.md) ·
  [Phase 5: injection, failover, Redis](docs/08-phase5-walkthrough.md) ·
  [Phase 6: tests, CI, docs](docs/09-phase6-walkthrough.md) ·
  [Dashboard login + UI](docs/10-dashboard-walkthrough.md)

## Known limitations
No streaming responses yet · regex-based detection (false positives/negatives possible) · budget is a soft limit · single tenant · login throttling is per instance. See [INTERVIEW.md §8](docs/INTERVIEW.md#8-honest-limitations-and-what-youd-do-next).
