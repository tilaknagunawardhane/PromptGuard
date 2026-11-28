# PromptGuard 🛡️

**A privacy firewall between employees and AI tools.**
PromptGuard sits between your company and AI providers (OpenAI, Claude, Gemini). It masks sensitive data before it leaves the company, restores it in the AI's answer, enforces budgets, and keeps a full audit trail. It's a drop-in replacement for the OpenAI API.

> Status: **Phase 1 done** (detection engine). See [PLAN.md](PLAN.md) for all phases.

---

## Tech stack
Java 21 · Spring Boot 3.5 · Spring Data JPA (Hibernate) · PostgreSQL 16 · Flyway · JUnit 5 + Mockito · Docker

## Run it (only Docker needed)

```bash
docker compose up --build -d     # build + start app and database
docker compose logs -f app       # watch the logs (Ctrl+C to stop watching)
docker compose run --rm tests    # run unit tests
docker compose down              # stop (data is kept)
docker compose down -v           # stop and delete the database data
```

App: http://localhost:8080 · Health: http://localhost:8080/actuator/health

## Try the API (PowerShell)

```powershell
# create a team
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/v1/teams -ContentType 'application/json' -Body '{"name":"Engineering","monthlyBudgetUsd":500}'

# list teams
Invoke-RestMethod http://localhost:8080/api/v1/teams
```

| Method | URL | Result |
|---|---|---|
| POST | `/api/v1/teams` | 201 created · 400 invalid · 409 duplicate |
| GET | `/api/v1/teams` | 200 list |
| GET | `/api/v1/teams/{id}` | 200 · 404 not found |
| POST | `/api/v1/scan` | 200 masked text + what was found · 400 blank text |

```powershell
# watch sensitive data get masked
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/v1/scan -ContentType 'application/json' -Body '{"text":"Email john@acme.com, card 4111 1111 1111 1111"}'
```

## Learning docs
1. [Java basics for this project](docs/01-java-basics.md)
2. [Architecture: how everything connects](docs/02-architecture.md)
3. [Phase 0 code walkthrough](docs/03-phase0-walkthrough.md)
4. [Phase 1 walkthrough: detection engine](docs/04-phase1-walkthrough.md)

## Project structure
```
src/main/java/com/promptguard/
├── detection/    detectors, detection + masking engine
├── controller/   HTTP endpoints
├── service/      business logic
├── repository/   database access
├── entity/       database tables as Java classes
├── dto/          JSON request/response shapes
└── exception/    custom exceptions + global error handler
src/main/resources/
├── application.yml
└── db/migration/   Flyway SQL migrations
```
