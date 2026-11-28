# 02: Architecture: How Everything Connects

Read [01-java-basics.md](01-java-basics.md) first if words like *class*, *interface* or *annotation* are new to you.

---

## 1. The big picture

```
┌─────────────┐   HTTP request (JSON)   ┌──────────────────────────────────┐
│  Employee / │ ──────────────────────► │        PromptGuard (Java)        │
│  Postman /  │                         │   Spring Boot app in Docker      │
│  curl       │ ◄────────────────────── │                                  │
└─────────────┘   HTTP response (JSON)  └───────┬──────────────────┬───────┘
                                                │ SQL              │ HTTPS (Phase 3)
                                                ▼                  ▼
                                    ┌──────────────────┐   ┌───────────────────┐
                                    │   PostgreSQL     │   │ OpenAI / Claude / │
                                    │ (Docker, too)    │   │ Gemini            │
                                    └──────────────────┘   └───────────────────┘
```

Two Docker containers run on your laptop:
1. **app**: our Java program (port `8080`)
2. **db**: PostgreSQL database (port `5432`)

`docker-compose.yml` starts both and connects them on a private network. Inside that network, the app reaches the database at the hostname `db`.

---

## 2. Layers: the most important idea in this project

Every feature is split into the same layers. Each layer has **one job** and only talks to the layer directly below it.

```
        HTTP request
             │
             ▼
┌───────────────────────────┐
│  CONTROLLER               │  "The receptionist"
│  TeamController           │  • Receives HTTP requests, reads JSON
│                           │  • Validates input (@Valid)
│                           │  • Calls the service, returns JSON
│                           │  ✗ No business logic, no SQL
└────────────┬──────────────┘
             │ calls a method, passes a DTO
             ▼
┌───────────────────────────┐
│  SERVICE                  │  "The brain"
│  TeamService              │  • Business rules ("team names must be unique")
│                           │  • Throws exceptions when rules are broken
│                           │  • Converts Entity ↔ DTO
│                           │  • Manages transactions (@Transactional)
└────────────┬──────────────┘
             │ calls a method, passes an Entity
             ▼
┌───────────────────────────┐
│  REPOSITORY               │  "The librarian"
│  TeamRepository           │  • Saves / finds / deletes rows
│                           │  • Spring writes the SQL for us
└────────────┬──────────────┘
             │ SQL
             ▼
        PostgreSQL table `teams`
```

**Why split it like this?**
- **Easy to change:** switch databases and only the repository layer changes.
- **Easy to test:** test the service with a fake repository.
- **Easy to read:** you always know where to look. Bug in a rule? Service. Wrong URL? Controller.
- **Interviewers expect it.** This is "layered architecture" / "separation of concerns".

---

## 3. The data objects that travel between layers

| Type | Example | Lives in | Purpose |
|---|---|---|---|
| **DTO** (Data Transfer Object) | `CreateTeamRequest`, `TeamResponse` | `dto` package | The shape of JSON going in and out. What the *outside world* sees. |
| **Entity** | `Team` | `entity` package | One row in a database table. What the *database* sees. |

**Why not just send the Entity as JSON?**
1. **Security:** `AppUser` has `passwordHash`. If we returned the entity, we would leak it. A DTO only contains what we choose.
2. **Stability:** we can rename a database column without breaking the API that clients use.
3. **Validation:** request DTOs carry rules like `@NotBlank`, and the database entity shouldn't care about HTTP input.

```
JSON  ──► CreateTeamRequest ──► (service) ──► Team entity ──► DB row
JSON  ◄── TeamResponse      ◄── (service) ◄── Team entity ◄── DB row
```

---

## 4. Full journey of one request: `POST /api/v1/teams`

Request body: `{"name": "Engineering", "monthlyBudgetUsd": 500.00}`

| Step | Where | What happens |
|---|---|---|
| 1 | **Tomcat** (web server inside Spring Boot) | Receives the HTTP request on port 8080 |
| 2 | **DispatcherServlet** (Spring) | Looks at the URL + method and finds `TeamController.createTeam()` |
| 3 | **Jackson** (JSON library) | Converts the JSON text into a `CreateTeamRequest` Java object |
| 4 | **Bean Validation** (`@Valid`) | Checks `@NotBlank`, `@PositiveOrZero`. If invalid, it throws `MethodArgumentNotValidException` |
| 5 | `TeamController.createTeam()` | Calls `teamService.createTeam(request)` |
| 6 | `TeamService.createTeam()` | Checks "does a team with this name exist?" via the repository. If yes, it throws `DuplicateResourceException` |
| 7 | `TeamService` | Builds a new `Team` entity and calls `teamRepository.save(team)` |
| 8 | **Hibernate** (JPA) | Generates `INSERT INTO teams ...` and runs it on PostgreSQL. The DB generates the `id` |
| 9 | `TeamService` | Converts the saved `Team` into a `TeamResponse` DTO |
| 10 | `TeamController` | Wraps it in `ResponseEntity` with status **201 Created** |
| 11 | **Jackson** | Converts `TeamResponse` into JSON text |
| 12 | Client | Receives `{"id":1,"name":"Engineering","monthlyBudgetUsd":500.00,"createdAt":"..."}` |

**If an exception is thrown anywhere** in steps 4–9, it travels up the call stack and **`GlobalExceptionHandler`** catches it, turning it into a clean JSON error with the right HTTP status (400, 404, 409...).

---

## 5. Package structure

```
src/main/java/com/promptguard/
├── PromptGuardApplication.java     ← main() starts everything
├── controller/   ← HTTP endpoints (receptionists)
├── service/      ← business logic (brains)
├── repository/   ← database access (librarians)
├── entity/       ← database tables as Java classes
│   └── enums: Role, DetectorType, PolicyAction
├── dto/          ← request/response shapes (JSON)
└── exception/    ← custom exceptions + GlobalExceptionHandler

src/main/resources/
├── application.yml              ← configuration (DB URL, port...)
└── db/migration/
    └── V1__initial_schema.sql   ← creates the tables (Flyway)
```

Phase 1 added `detection/` (see [04-phase1-walkthrough.md](04-phase1-walkthrough.md)).
Phase 2 added `policy/` and `security/` (see [05-phase2-walkthrough.md](05-phase2-walkthrough.md)). Since Phase 2, every request first passes through the Spring Security filter chain, which checks the API key and the role **before** the controller runs.
Phase 3 added `gateway/` (with `gateway/provider/`) and the shared `ProtectionService` (see [06-phase3-walkthrough.md](06-phase3-walkthrough.md)). The gateway's `/v1/chat/completions` is the main product endpoint; everything else supports it.
Phase 4 added `limits/` (rate limiter, budgets), `config/` (Clock bean), usage reports, audit search and the keyword detector (see [07-phase4-walkthrough.md](07-phase4-walkthrough.md)). Since V3, `audit_logs` also has `team_id`, a snapshot of the user's team at request time.
Phase 5 added `cache/` and `sync/`, the `AiRouter` (failover + circuit breakers) and a third container, **Redis**, used for the response cache, shared rate limits and keyword sync. Redis is optional: when it's down, the app falls back to in-memory behavior (see [08-phase5-walkthrough.md](08-phase5-walkthrough.md)).
Phase 6 added `config/OpenApiConfig` (Swagger), integration tests in `src/test/java/com/promptguard/it/` (Testcontainers), the CI workflow in `.github/workflows/ci.yml` and `scripts/demo.ps1` (see [09-phase6-walkthrough.md](09-phase6-walkthrough.md)).
The dashboard extra added email + password login (`AuthService`, `SessionService`, table `user_sessions` in V5) and a static UI in `src/main/resources/static/dashboard/`. The auth filter now accepts two kinds of bearer token: `pg_` API keys and `pgs_` session tokens, both hashed and checked against the same role rules (see [10-dashboard-walkthrough.md](10-dashboard-walkthrough.md)).

---

## 6. Database model (Phase 0)

```
┌──────────────────┐ 1        * ┌─────────────────────┐
│      teams       │────────────│     app_users       │
├──────────────────┤            ├─────────────────────┤
│ id (PK)          │            │ id (PK)             │
│ name (unique)    │            │ email (unique)      │
│ monthly_budget_  │            │ full_name           │
│   usd            │            │ password_hash       │
│ created_at       │            │ api_key_hash        │
└──────────────────┘            │ role                │
                                │ team_id (FK→teams)  │
                                │ active              │
                                │ created_at          │
                                └──────────┬──────────┘
                                           │ 1
                                           │
                                           │ *
┌──────────────────┐            ┌──────────┴──────────┐
│  policy_rules    │            │     audit_logs      │
├──────────────────┤            ├─────────────────────┤
│ id (PK)          │            │ id (PK)             │
│ detector_type    │            │ user_id (FK)        │
│   (unique)       │            │ decision            │
│ action           │            │ masked_prompt       │
│ enabled          │            │ detection_count     │
│ updated_at       │            │ provider, model     │
└──────────────────┘            │ prompt_tokens       │
                                │ completion_tokens   │
                                │ cost_usd            │
                                │ latency_ms          │
                                │ created_at          │
                                └─────────────────────┘
```

**Relationships** (read `1 ── *` as "one to many"):
- One **team** has many **users**. Each user belongs to one team (`team_id` foreign key).
- One **user** has many **audit logs**.
- **policy_rules** stands alone: one row per data type (EMAIL → MASK, CREDIT_CARD → BLOCK...).

**Design decisions:**
- **`audit_logs.masked_prompt`, never the raw prompt.** If the audit table leaked, it would leak the very data we promised to protect.
- **`*_hash` columns.** Passwords and API keys are stored as one-way hashes (Phase 2).
- **Money is `NUMERIC(12,4)` in SQL and `BigDecimal` in Java.** Never `double` for money: `0.1 + 0.2 = 0.30000000000000004` with doubles.
- **Enums stored as text** (`'MASK'`, not `1`), so the table is readable and reordering the enum can't corrupt data.
- **Flyway migrations** create the tables. Hibernate only *validates* that the Java entities match. The schema is version-controlled SQL, which is the safe, professional way.

---

## 7. Spring "magic" explained: Dependency Injection

You will see constructors like this and wonder who calls them:

```java
public TeamService(TeamRepository teamRepository) {
    this.teamRepository = teamRepository;
}
```

**Nobody in our code calls `new TeamService(...)`.** At startup, Spring:
1. Scans every class with `@RestController`, `@Service`, `@Repository`, `@Component`...
2. Creates **one object of each** (called a *bean*).
3. Looks at each constructor, sees it needs a `TeamRepository`, and passes in the bean it created.

This is **Dependency Injection (DI)**: a class *declares* what it needs, and Spring *provides* it.

```
Spring creates:  TeamRepository ──injected into──► TeamService ──injected into──► TeamController
```

**Why?** Classes don't build their own dependencies, so in tests we can pass in a fake `TeamRepository`. This is called *loose coupling*.

---

## 8. Exceptions: how errors flow

```
TeamService.getTeam(99)
   └─ repository returns Optional.empty()
   └─ throw new ResourceNotFoundException("Team", 99)
            │  (exception travels UP; no catch in service or controller)
            ▼
GlobalExceptionHandler.handleNotFound(...)   ← @RestControllerAdvice catches it
            │
            ▼
HTTP 404  {"status":404,"error":"Not Found","message":"Team with id 99 not found", ...}
```

| Exception | Thrown when | HTTP status |
|---|---|---|
| `ResourceNotFoundException` | ID doesn't exist | 404 Not Found |
| `DuplicateResourceException` | Unique value already taken | 409 Conflict |
| `MethodArgumentNotValidException` (Spring's) | `@Valid` fails | 400 Bad Request |
| `HttpMessageNotReadableException` (Spring's) | Broken JSON | 400 Bad Request |
| any other `Exception` | Unexpected bug | 500 Internal Server Error |

**Why custom exceptions?** The service just says *what* went wrong (`throw new ResourceNotFoundException(...)`). It doesn't need to know about HTTP. One central class decides how every error looks. That keeps the code consistent and DRY (Don't Repeat Yourself).
