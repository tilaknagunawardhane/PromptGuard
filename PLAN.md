# PromptGuard: Project Plan

> A privacy firewall between employees and AI tools (ChatGPT, Claude, Gemini).
> It masks sensitive data before it leaves the company, controls AI spending, and keeps a full audit trail.

Tick each box `[x]` when it is done. Every phase ends with code that **runs** and is **committed to Git**.

---

## Phase 0: Foundation (setup) ✅
**Goal:** An empty but working Spring Boot app running in Docker with a PostgreSQL database.

- [x] Phase plan (this file)
- [x] Learning docs: Java basics, architecture, code walkthrough
- [x] Spring Boot project skeleton (Maven, Java 21)
- [x] Dockerfile + docker-compose (app + PostgreSQL), so nothing needs installing except Docker
- [x] Database schema with Flyway migrations
- [x] Entities: `Team`, `AppUser`, `PolicyRule`, `AuditLog`
- [x] Repositories (database access)
- [x] First complete feature: **Teams API** (create / list / get), the template for every later feature
- [x] Global error handling (clean JSON errors)
- [x] Git repository + first commit

**What you learn:** classes, objects, annotations, Spring Boot layers, JPA, Docker basics.

---

## Phase 1: The detection engine (the heart of the project) ✅
**Goal:** Given any text, find sensitive data and mask it in a reversible way.

- [x] `Detector` interface + `RegexDetector` base class + one class per data type:
  - [x] `EmailDetector`
  - [x] `PhoneDetector`
  - [x] `CreditCardDetector` (with **Luhn check**, so most random numbers are not flagged)
  - [x] `ApiKeyDetector` (OpenAI / Anthropic / AWS / GitHub / Google / Slack / private keys)
  - [x] `NationalIdDetector` (US SSN; add your country as an exercise)
- [x] `Detection` record (type, start, end, value), with the value hidden in `toString()`
- [x] `DetectionService`: runs all detectors, resolves overlaps, sorts
- [x] `MaskingService.mask()`: replaces values with tokens like `<EMAIL_1>` and keeps a token map
- [x] `MaskingService.unmask()`: puts the real values back into the AI response
- [x] `POST /api/v1/scan` endpoint to test detection without calling any AI
- [x] Unit tests for every detector + services + web test (64 tests total)
- [x] Walkthrough: [docs/04-phase1-walkthrough.md](docs/04-phase1-walkthrough.md)

**What you learn:** interfaces, polymorphism, Strategy pattern, regex, `List`/`Map`, records, unit testing.

---

## Phase 2: Policy engine + security ✅
**Goal:** Admins decide what happens to each data type, and only known users can use the gateway.

- [x] `PolicyService`: for each detection, look up the rule → `ALLOW` / `MASK` / `BLOCK`
- [x] Overall decision: strictest action wins (one BLOCK blocks the whole prompt)
- [x] Safe defaults: missing rule → MASK, disabled rule → ALLOW
- [x] `/scan` now shows the decision, what blocked it, and an action per finding
- [x] Policy admin API: list / update rules
- [x] User management API: create, list, get, rotate API key, deactivate (soft delete)
- [x] `GET /api/v1/me`
- [x] Spring Security:
  - [x] API-key login (`Authorization: Bearer pg_...`), same style as OpenAI
  - [x] Role rules in one place, deny-by-default
  - [x] JSON 401 / 403 errors
- [x] API keys stored as **SHA-256 hashes** (why not BCrypt: see walkthrough). Passwords + BCrypt come with the dashboard login in Phase 6
- [x] First-admin bootstrap (key from `.env` or printed once)
- [x] 91 tests passing
- [x] Walkthrough: [docs/05-phase2-walkthrough.md](docs/05-phase2-walkthrough.md)

**What you learn:** Spring Security filters, authentication vs authorization, hashing, enums as ordered values, soft deletes, N+1 queries.

---

## Phase 3: The gateway (drop-in OpenAI-compatible API) ✅
**Goal:** Companies change ONE setting (the base URL) and all their AI traffic is protected.

- [x] `POST /v1/chat/completions`: same request/response format as OpenAI (+ `X-PromptGuard-*` headers)
- [x] `ProtectionService`: detect → policy → mask shared by /scan and the gateway (refactor)
- [x] `MaskingContext`: same token for the same value across all messages
- [x] `AiProvider` interface + `MockAiProvider` (default, free, offline)
- [x] `OpenAiProvider` (real calls, key from env var, timeouts, fails fast without a key)
- [x] Full pipeline: authenticate → protect → block? → call AI → restore → cost → audit
- [x] Audit log for every request: COMPLETED / BLOCKED / FAILED (masked prompt only), Flyway V2
- [x] Token counts + cost per request (configurable price list, dated model names)
- [x] OpenAI-format errors: 400 `policy_violation`, 502 `upstream_error`
- [x] `GET /api/v1/audit-logs` (paginated, compliance/admin)
- [x] 113 tests passing
- [x] Walkthrough: [docs/06-phase3-walkthrough.md](docs/06-phase3-walkthrough.md)
- [ ] (moved to Phase 5) scan the AI's response for new sensitive data
- [ ] (later) streaming responses (`stream: true`)

**What you learn:** HTTP clients (`RestClient`), JSON mapping (Jackson), the Adapter pattern, transactions.

---

## Phase 4: Budgets, limits, reports ✅
**Goal:** Control cost and give managers visibility.

- [x] Monthly budget per team (0 = unlimited): 429 `insufficient_quota` when spent; budget status + update endpoints
- [x] Rate limiting per user (token bucket, default 60/min): 429 + `Retry-After`
- [x] `audit_logs.team_id` snapshot + `(team_id, created_at)` index (Flyway V3)
- [x] Usage API: requests, blocked, tokens, cost per team / user / model, date range, totals
- [x] Data-level authorization: TEAM_ADMIN only sees their own team's usage and budget
- [x] Audit log search: filters (user, team, outcome, decision, from, to) with JPA Specifications
- [x] Custom company keywords: detector with cached pattern + management API
- [x] 147 tests passing (incl. a 50-thread concurrency test)
- [x] Walkthrough: [docs/07-phase4-walkthrough.md](docs/07-phase4-walkthrough.md)

**What you learn:** `BigDecimal` for money, JPQL queries, pagination, the Streams API, concurrency basics.

---

## Phase 5: Advanced features (V2) ✅
- [x] Prompt-injection detection, skipped for trusted system/developer messages (Flyway V4 rule: BLOCK)
- [x] Response scanning: new sensitive data in the AI's answer is redacted (`[REDACTED_EMAIL]`)
- [x] Multi-provider routing + failover (`AI_ROUTING=openai,mock`) with Resilience4j circuit breakers
- [x] `GET /api/v1/providers`: circuit state per provider
- [x] Redis in docker-compose (`REDIS_ENABLED`)
- [x] Redis response cache keyed by the MASKED request (temperature 0 only, 60 min TTL)
- [x] Redis rate limiter (atomic Lua token bucket) with in-memory fallback
- [x] Keyword sync across instances: Spring event (after commit) + Redis pub/sub
- [x] Graceful degradation when Redis is down
- [x] 182 tests passing
- [x] Walkthrough: [docs/08-phase5-walkthrough.md](docs/08-phase5-walkthrough.md)

**What you learn:** circuit breakers, caching, atomic scripts, pub/sub, events, trust boundaries, fail-open vs fail-closed.

---

## Phase 6: Quality and interview readiness ✅
- [x] Swagger / OpenAPI docs (`/swagger-ui.html`, `/v3/api-docs`)
- [x] Integration tests with Testcontainers: 12 tests on real PostgreSQL + Redis
- [x] `docker compose run --rm integration-tests`
- [x] GitHub Actions CI: all tests + Docker image build on every push
- [x] Live demo script (`scripts/demo.ps1`), tested in Windows PowerShell 5.1
- [x] Interview guide ([docs/INTERVIEW.md](docs/INTERVIEW.md))
- [x] README rewrite: features, architecture diagram, quick start, API table
- [x] Walkthrough: [docs/09-phase6-walkthrough.md](docs/09-phase6-walkthrough.md)

## Extra: dashboard login + admin UI ✅
- [x] Email + password login (BCrypt cost 12, 72-byte limit), timing-safe, one error message
- [x] Revocable session tokens (`pgs_...`, hashed in `user_sessions`, 8 h, hourly cleanup), Flyway V5
- [x] Brute-force protection (5 attempts/min per email) with memory-safe cleanup
- [x] First admin password from `BOOTSTRAP_ADMIN_PASSWORD`; others via `PUT /api/v1/me/password`
- [x] Dashboard (plain HTML/CSS/JS): Overview, Try a prompt, Audit log, Usage, Policies, Keywords, Users, Account
- [x] Strict Content-Security-Policy, XSS-safe rendering, no inline scripts
- [x] 213 tests (197 unit + 16 integration); checked in a real browser
- [x] Walkthrough: [docs/10-dashboard-walkthrough.md](docs/10-dashboard-walkthrough.md)

## Backlog: optional extras (pick any)
- [ ] Approval workflow (blocked prompt → "request exception" → manager approves)
- [ ] Real-time alerts + user risk score (`@Async`, Spring events)
- [ ] Monthly compliance report (CSV / PDF)
- [ ] Streaming responses (`stream: true`, Server-Sent Events)
- [ ] Multi-tenancy (many companies in one deployment)
- [ ] Test coverage report in CI (JaCoCo)

---

## Interview checklist ✅
- [x] README with architecture diagram and "why" for each decision
- [x] Runs with one command: `docker compose up`
- [x] Tests pass (194), CI on every push
- [x] Live demo script: masked prompt → blocked card → audit log, cache, budgets
- [ ] **You:** push, check the CI badge is green, rehearse the demo 2–3 times with [INTERVIEW.md](docs/INTERVIEW.md)
