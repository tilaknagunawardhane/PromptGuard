# PromptGuard: Interview Guide

Everything you need to present this project: the pitch, the demo, the design decisions, the bugs you found, and answers to the questions interviewers usually ask.

---

## 1. The 30-second pitch

> "Companies want employees to use AI tools, but people paste customer data, card numbers and API keys into ChatGPT. Many companies respond by banning AI.
> I built **PromptGuard**, a gateway that sits between employees and AI providers. It **masks sensitive data before the AI sees it and restores it in the answer**, so people get full, useful replies with zero exposure. It also blocks forbidden data and prompt-injection attacks, controls cost with team budgets and rate limits, keeps a full audit trail, and fails over between AI providers.
> It's a **drop-in replacement for the OpenAI API**: companies change one URL.
> It's built with **Java 21 and Spring Boot**, PostgreSQL, Redis and Docker, has an admin dashboard, and 213 automated tests including integration tests against real databases."

## 2. The 2-minute version (add these)

- **The clever part:** reversible masking. `john@acme.com` becomes `<EMAIL_1>` for the AI, and the answer's `<EMAIL_1>` becomes `john@acme.com` again for the user. The same value always gets the same token, so the AI can still reason about "the same person".
- **Security layers:** API-key auth with role-based access, a configurable policy per data type (ALLOW / MASK / BLOCK), prompt-injection detection that trusts the company's system prompt but not user text, and scanning of the AI's **answer** for data it leaked itself.
- **Operations:** monthly team budgets, per-user rate limiting (token bucket, shared via Redis with an atomic Lua script), usage reports, circuit breakers with failover between providers, a Redis cache keyed by the *masked* prompt.
- **Quality:** layered architecture, Flyway migrations, 197 unit + 16 integration tests (Testcontainers), CI on GitHub Actions, Swagger docs, everything runs with `docker compose up`.

---

## 3. Live demo (3 minutes)

```powershell
docker compose up -d
```
```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\demo.ps1
```
Press Enter between steps and narrate:

| Step | Say |
|---|---|
| 0 Setup | "An admin creates a team with a $50 budget and an employee. The employee gets their own key, never the company's OpenAI key." |
| 1 Masking | "Look at the middle line: that's what the AI actually received. The employee still gets the real email back." |
| 2 Blocking | "Card numbers are on BLOCK. The AI is never called, and it's in the audit log." |
| 3 Injection | "An attack from the user is blocked. The same words in the company's own system prompt are allowed: trust boundaries." |
| 4 Response scan | "Here the AI itself leaks an email and a key. We scan the answer before it reaches the user." |
| 5 Cache | "John and Jane send the same request. The second is a cache hit, and Jane still gets *her* email, because the cache key is the masked prompt. No secrets in Redis." |
| 6 Cost | "Budget status, usage per user, and provider health with circuit breaker state." |

Then open **http://localhost:8080** and sign in to the dashboard:
- **Audit log:** "every request, prompts stored masked. Blocked ones never reached the AI."
- **Try a prompt:** paste something with an email and a card number, and show the highlighted tokens and BLOCK.
- **Policies:** switch CREDIT_CARD to MASK, re-run the prompt, and the decision changes instantly. Switch it back.
- **Users:** create a user, and point out that the key is shown once because only its hash is stored.

Finally `http://localhost:8080/swagger-ui.html` for the generated API docs.

**If something fails during the demo:** stay calm, run `docker compose ps` and `docker compose logs app`. Debugging live is also a skill they're evaluating.

---

## 4. Architecture

```mermaid
flowchart LR
    C[Employee / any OpenAI client] -->|Bearer pg_ key| F[Security filter<br/>API key + roles]
    F --> G[GatewayController<br/>/v1/chat/completions]
    G --> S[GatewayService pipeline]
    S --> L[Limits<br/>rate limit + budget]
    S --> P[ProtectionService<br/>detect → policy → mask]
    S --> CA[(Redis cache)]
    S --> R[AiRouter<br/>failover + circuit breakers]
    R --> O[OpenAI]
    R --> M[Mock AI]
    S --> RS[Response scan<br/>+ restore tokens]
    S --> A[(PostgreSQL<br/>audit log)]
```

**Layers:** Controller (HTTP only) → Service (business rules) → Repository (database). DTOs at the edges, entities inside.

**Gateway pipeline:** limits → validate → protect → blocked? → cache or AI (with failover) → scan answer → restore → cost → audit → respond.

---

## 5. Design decisions (with the "why")

| Decision | Why |
|---|---|
| **Copy OpenAI's API format exactly** | Adoption cost is zero: change one URL. Extra info goes in `X-PromptGuard-*` headers so the body stays compatible |
| **Reversible tokens, same value → same token** | The answer stays useful and the AI can still tell people apart |
| **Store only masked prompts in the audit log** | A leaked audit table must not leak the data we protect |
| **Strategy + Template Method for detectors** | New data type = one new class; shared regex loop written once |
| **Policy in the database, strictest action wins** | Compliance changes rules without a deploy; one card number blocks the whole prompt |
| **Missing rule → MASK** | Fail safe: when unsure, protect |
| **SHA-256 for API keys, not BCrypt** | Keys are 256-bit random (nothing to guess), and we need deterministic lookup. BCrypt is for weak human passwords |
| **Deny-by-default security rules** | A new endpoint without a rule is locked, never accidentally public |
| **No `@Transactional` on the gateway** | AI calls take seconds (would hold DB connections), and a rollback would erase blocked/failed audit rows |
| **Audit has its own transaction** | Evidence survives exceptions |
| **`team_id` snapshot on audit rows** | Spending stays with the team that made it, even if the user moves |
| **Usage via SQL `GROUP BY`** | The database sums millions of rows; Java gets a handful |
| **Token bucket rate limiting** | Allows bursts but never exceeds the average rate (fixed windows allow 2× at boundaries) |
| **Redis Lua script for shared limits** | Read-decide-write must be atomic across instances |
| **Circuit breaker per provider** | A dead provider costs 0.02 s instead of a timeout per request |
| **Cache keyed by the masked prompt, temperature 0 only** | No secrets in Redis, more hits, no change to creative answers |
| **Graceful degradation (fail-open) for Redis** | A cache outage must not become a product outage. The policy engine fails *closed* |
| **Flyway owns the schema, Hibernate only validates** | Versioned, reviewable SQL; no surprise schema changes |
| **Testcontainers integration tests** | Real PostgreSQL/Redis catch what mocks can't (queries, scripts, flush timing) |

---

## 6. Bug stories (interviewers love these)

Pick 2–3. Each one shows you test, observe, and learn.

1. **Luhn coincidence (Phase 1):** a test said an invoice number isn't a card, but it passed the Luhn check, since about 1 in 10 random numbers do. *Lesson:* know your algorithm's limits; document trade-offs.
2. **Phone regex swallowed `)` (Phase 1):** found in a live demo, `(+1 555…)` lost its bracket. Fixed the regex, added a regression test.
3. **Stale `updatedAt` (Phase 2):** `@PreUpdate` runs at *flush*, after we'd built the response. Fixed with `saveAndFlush`. Now guarded by an integration test.
4. **Lost admin key (Phase 2):** the generated key lived only in the container log, which disappears on rebuild. Moved it to a git-ignored `.env`. *Lesson:* secrets need a deliberate home.
5. **Rate limit not applied (Phase 4):** the setting never reached the container because `docker-compose.yml` didn't pass it through. Unit tests were green. *Lesson:* test the deployed system.
6. **The compiler as a safety net (Phase 5):** adding a new enum value broke the build until it was handled in an exhaustive `switch`.

---

## 7. Likely questions and good answers

### Java / Spring basics
**What is dependency injection and why use it?**
Classes declare what they need in their constructor; Spring creates and passes the objects. It gives loose coupling: in tests I pass fakes, e.g. `new TeamService(mockRepository)`.

**Why constructor injection instead of `@Autowired` fields?**
Dependencies can be `final`, the class can't exist half-initialized, and tests don't need Spring.

**Difference between `@Component`, `@Service`, `@Repository`, `@RestController`?**
All create beans. The names document the layer; `@Repository` also translates database exceptions; `@RestController` adds HTTP handling and JSON responses.

**Checked vs unchecked exceptions? Why are yours unchecked?**
Checked ones must be declared or caught. Mine extend `RuntimeException`, so they travel up to one `@RestControllerAdvice` that maps them to HTTP statuses, without `throws` clutter in every layer.

**Why records for DTOs but not entities?**
Records are immutable data carriers, which is perfect for requests and responses. JPA needs a no-arg constructor and mutable fields, so entities are classes.

**`equals` vs `==`? Any trap in your code?**
`==` compares references. For `Long` ids I use `.equals()`: `==` works for -128..127 (cached) and silently fails above. For `BigDecimal` I use `compareTo`, because `equals` also compares scale (`5.0 ≠ 5.00`).

### Database / JPA
**What is the N+1 problem? Where did you meet it?**
Loading 100 users and then each user's team runs 1 + 100 queries. I used `@EntityGraph` to JOIN the team in one query (user list, audit search).

**What does `@Transactional` do? When did you avoid it?**
All-or-nothing database work. I avoided it on the gateway because AI calls are slow and an exception would roll back the audit row.

**Why Flyway?**
Versioned SQL migrations in Git. Every environment gets the same schema; I never edit an applied migration, I add V2, V3, V4.

**How do you query with many optional filters?**
JPA Specifications: one small condition per filter that's set, combined with AND (audit search: 6 filters, 64 combinations, one method).

### Security
**Authentication vs authorization?**
Who you are (API key → user) vs what you may do (role rules in `SecurityConfig`, plus data-level checks like "a team admin only sees their own team").

**Why is CSRF disabled?**
CSRF abuses cookies a browser sends automatically. We authenticate with a header a malicious site can't add. If I add cookie login, CSRF goes back on.

**How do you store API keys? Passwords?**
Keys: SHA-256 hash, shown once at creation. Passwords would use BCrypt (slow and salted), because humans choose weak passwords.

**How does dashboard login work? Why not JWT?**
Email + password checked with BCrypt, then a random `pgs_` session token whose SHA-256 hash is stored in the database (8 h expiry). Unlike a JWT, it can be revoked instantly: logout deletes the row. The token goes in a header like API keys, so CSRF can't happen, and a strict Content-Security-Policy plus text-only DOM rendering protect against XSS.

**How do you protect the login itself?**
5 attempts per minute per email (429 + Retry-After), the same error for unknown email and wrong password, and BCrypt runs even for unknown emails so response time doesn't reveal which accounts exist (timing attack). The attempt counters are cleaned up so random emails can't exhaust memory.

**How do you stop prompt injection? Is it perfect?**
Regex heuristics on user text only, blocked by policy. Not perfect: attackers can rephrase. Real defense is layered (least privilege for the AI, scanning outputs, human review for risky actions).

### Concurrency / scale
**Explain a race condition you handled.**
Two requests from one user taking the last rate-limit token at the same time. In memory: `synchronized` on the bucket + `ConcurrentHashMap.computeIfAbsent`; tested with 50 threads. Across servers: an atomic Redis Lua script.

**What breaks with 3 instances, and what did you do?**
In-memory rate limits and keyword caches. Fixed with Redis (shared buckets, pub/sub to refresh keywords after commit).

**What is a circuit breaker?**
After too many failures it stops calling a provider for a while (OPEN), then tests it (HALF_OPEN) before trusting it again (CLOSED). It turns timeouts into instant failover.

### Testing
**How did you test this?**
182 unit tests (JUnit 5, Mockito, AssertJ, parameterized tests, a concurrency test), web-layer tests with MockMvc, and 12 integration tests booting the whole app against real PostgreSQL and Redis via Testcontainers. CI runs all of them on every push.

**Unit vs integration tests?**
Unit tests check one class's logic quickly with fakes. Integration tests check the pieces together, e.g. JPQL queries, the Lua script, flush timing, and the after-commit event, which mocks can't prove.

---

## 8. Honest limitations (and what you'd do next)

Saying these confidently is a strength:
- **Streaming responses** (`stream: true`) aren't supported yet. Next step: Server-Sent Events.
- **Regex detection** has false positives/negatives. Next step: add an ML-based PII detector behind the same `Detector` interface.
- **Budget is a soft limit** (concurrent requests can overshoot slightly). Exact version: reserve-then-settle with locking.
- **Single tenant.** Multi-tenancy needs a tenant id on every table and request.
- **Dashboard is plain JavaScript:** fine at this size; a bigger UI would move to React/Vue with a build step.

---

## 9. Numbers to remember
- **7 phases**, built incrementally, each one committed to Git
- **213 tests** (197 unit + 16 integration), CI on every push
- **5 Flyway migrations**, **3 containers** (app, PostgreSQL, Redis)
- **7 detector types** (email, phone, card + Luhn, API key, national ID, custom keywords, prompt injection)
- Failover in **0.02 s** once a provider's circuit is open
