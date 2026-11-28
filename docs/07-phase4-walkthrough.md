# 07: Phase 4 Walkthrough: Budgets, Limits, Reports, Keywords

Phase 4 turns PromptGuard from "safe" into "manageable": managers can **control cost** and **see usage**.

| Feature | Endpoint / effect |
|---|---|
| Rate limit per user | gateway → **429** + `Retry-After` |
| Monthly team budget | gateway → **429** `insufficient_quota`; `GET/PUT /api/v1/teams/{id}/budget` |
| Usage reports | `GET /api/v1/usage?groupBy=TEAM\|USER\|MODEL&from&to&teamId` |
| Audit search filters | `GET /api/v1/audit-logs?userId&teamId&outcome&decision&from&to&page&size` |
| Custom keywords | `GET/POST/DELETE /api/v1/keywords` → masked as `<CUSTOM_KEYWORD_1>` |

The gateway pipeline now starts with the limits:
```
0. rateLimiter.acquire(user)       memory only, no DB    → 429 + Retry-After
   budgetService.checkCanSpend(team) one indexed SUM query → 429 insufficient_quota
1. validate … 8. respond                                   (Phase 3, unchanged)
```
**Cheapest check first.** The rate limiter needs no database, so a flood of requests is stopped before it costs anything. Rejected requests are **not audited**: otherwise a flood would flood the audit table, which is exactly what rate limiting prevents.

---

## 1. New Java and Spring concepts

| Concept | Where | Explanation |
|---|---|---|
| **Token bucket algorithm** | `TokenBucket` | Smooth rate limiting that allows short bursts |
| **`synchronized`** | `TokenBucket` methods | Only one thread at a time may run them on the same object |
| **`ConcurrentHashMap.computeIfAbsent`** | `RateLimiter` | Thread-safe map; atomic "get or create" |
| **`volatile`** | `KeywordDetector.pattern` | Every thread sees the newest value immediately |
| **Concurrency testing** | `RateLimiterTest` | `ExecutorService`, `CountDownLatch`, `AtomicInteger` |
| **`LongSupplier` / injected time** | `RateLimiter`, `Clock` bean | Make time controllable in tests |
| **`Clock.fixed(...)`** | `BudgetServiceTest` | Freeze "now" at any date |
| **`YearMonth`, `LocalDate`, `ZoneOffset.UTC`** | budget / date ranges | Calendar logic done right |
| **Two constructors + `@Autowired`** | `RateLimiter` | Tell Spring which constructor to use |
| **`@Value` with default** | `RateLimiter` | `${promptguard.rate-limit.requests-per-minute:60}` |
| **`BigDecimal.compareTo` vs `equals`** | `BudgetService` | `equals` also compares scale: `5.0 ≠ 5.00` |
| **`BigDecimal.setScale`** | `BudgetExceededException` | Round money for display |
| **JPQL `@Query`** | `AuditLogRepository` | SQL-like queries on entities |
| **`select new ...UsageRow(...)`** | usage queries | Build result objects directly from a `GROUP BY` |
| **`sum(case when ... then 1 else 0 end)`** | usage queries | Count rows matching a condition |
| **Optional filter `(:p is null or x = :p)`** | usage queries | One query, filter on or off |
| **JPA Specifications** | `AuditLogSpecifications` | Build dynamic WHERE clauses from optional filters |
| **`@EntityGraph` on an overridden method** | `AuditLogRepository.findAll` | Add JOINs to an inherited method |
| **`Stream.reduce`** | `UsageReport.total` | Fold many rows into one total |
| **`@PostConstruct`** | `KeywordDetector.refresh` | Run code once after the bean is created |
| **`Pattern.quote`** | `KeywordDetector` | Treat user text literally inside a regex |
| **Regex flags `CASE_INSENSITIVE \| UNICODE_CASE`** | `KeywordDetector` | Combine flags with bitwise OR |
| **`@DateTimeFormat(iso = DATE)`** | controllers | Parse `2026-11-01` from the URL |
| **Nested enum** `UsageReport.UsageGroupBy` | usage | An enum declared inside a record |
| **`doThrow(...).when(mock).voidMethod()`** | `GatewayServiceTest` | Make a void mock method throw |
| **Denormalization (snapshot column)** | `audit_logs.team_id` | Store a copy of data to keep history correct |
| **Expression index** | `LOWER(keyword)` in V3 | Unique ignoring case, enforced by the DB |
| **Data-level authorization** | `UsageService`, `BudgetService` | Who sees WHICH ROWS, beyond URL rules |

---

## 2. Rate limiting: the token bucket

```
capacity = 60 tokens, refills at 60 per minute (1 per second), smoothly

 time:     0s        0.1s ... (60 fast requests)        1s           2s
 tokens:   60  →  59  →  ...  →  0  → request 61: 429    1  → OK      1 → OK
```
- **Why not "count per calendar minute"?** A fixed window allows 60 at 10:00:59 and 60 more at 10:01:00, so 120 in 2 seconds. The bucket can never exceed the rate on average.
- **`Retry-After`** tells the client how many seconds until a token returns. OpenAI SDKs read it and retry automatically.

### Thread safety (classic interview topic)
Two requests from the same user arrive at the same instant on two threads:
```
Thread A: reads tokens = 1          Thread B: reads tokens = 1
Thread A: tokens = 0, allow         Thread B: tokens = 0, allow    ← 2 allowed with 1 token!
```
This is a **race condition**. Fixes used:
| Problem | Fix |
|---|---|
| Two threads changing one bucket | `synchronized` methods: one thread at a time per bucket |
| Two threads creating a bucket for the same new user | `ConcurrentHashMap.computeIfAbsent`: atomic, one bucket |

`RateLimiterTest.isCorrectUnderConcurrentAccess` fires **50 threads at once** (released together by a `CountDownLatch`) at a limit of 10 and checks that **exactly 10** succeed.

### Testable time
`TokenBucket` takes `nowNanos` as a parameter and `RateLimiter` takes a `LongSupplier` clock. Tests "jump" 61 seconds with `now.set(...)`, with no `Thread.sleep()`, no slow or flaky tests.

**Limitation:** buckets live in this server's memory. With 3 instances behind a load balancer, each allows 60. A shared store (Redis) fixes that; it's listed in Phase 5.

---

## 3. Team budgets

| Rule | Why |
|---|---|
| Period = calendar month, UTC | Matches how invoices work; UTC avoids time-zone surprises |
| `0` = unlimited | Existing teams keep working; explicit opt-in to limits |
| Users without a team aren't limited | Admins/compliance officers aren't billed to a team |
| Only COMPLETED requests cost money | Blocked/failed requests never reached a paid model |
| TEAM_ADMIN sees only their team (else **404**) | 404 doesn't even reveal another team exists |

### `audit_logs.team_id`: why a snapshot column?
Without it we'd compute spending via `audit_logs → app_users → team`. Then if Nimal moves from Support to Sales, **all his past Support spending would jump to Sales**. Storing the team at request time ("denormalizing") keeps history correct, and the budget query needs no join. Index `(team_id, created_at)` matches the query exactly.

### Soft limit (be honest about it)
We check *money spent so far* **before** calling the AI. We can't know a request's cost in advance, and 5 simultaneous requests all pass the check together, so a team can overshoot by a few requests' worth. An exact limit would need "reserve money first, settle later" plus locking. That's a deliberate trade-off: simple and fast, slightly over budget at worst.

### `BigDecimal` traps
```java
new BigDecimal("5.0").equals(new BigDecimal("5.00"))     // false! (different scale)
new BigDecimal("5.0").compareTo(new BigDecimal("5.00"))  // 0 → equal ✓
```
Always use `compareTo` for money comparisons.

---

## 4. Usage reports: let the database do the math

```java
@Query("""
    select new com.promptguard.dto.UsageRow(
        coalesce(t.name, '(no team)'), count(a),
        sum(case when a.outcome = ...BLOCKED then 1L else 0L end),
        sum(a.promptTokens), sum(a.completionTokens), sum(a.costUsd))
    from AuditLog a left join a.team t
    where a.createdAt >= :from and a.createdAt < :to
      and (:teamId is null or t.id = :teamId)
    group by t.name
    """)
```
- **Why not load rows into Java and add them up?** A month can have millions of audit rows. `GROUP BY` in PostgreSQL returns a handful of rows; Java never sees the rest.
- **`select new`** calls `UsageRow`'s constructor once per result row.
- **`(:teamId is null or ...)`**: one query serves "all teams" and "one team".
- **SQL SUM of nothing is NULL**, so `UsageRow`'s compact constructor turns NULLs into 0.
- **Totals** are added in Java with `Stream.reduce` (only a few rows, so that's cheap).

### Date ranges: inclusive for people, exclusive end for code
`?from=2026-11-01&to=2026-11-30` → `createdAt >= 2026-11-01T00:00Z AND createdAt < 2026-12-01T00:00Z`. An exclusive end catches every moment of Nov 30th, even 23:59:59.999. Max range is 366 days, to protect the database.

### Data-level authorization
SecurityConfig says **who** may call `/usage`. `UsageService` decides **which rows**: a TEAM_ADMIN's `teamId` is *replaced* with their own team, whatever they ask for. URL rules can't express "only your rows".

---

## 5. Audit search: JPA Specifications

6 optional filters = **64** combinations, far too many repository methods. A `Specification` is one condition as a lambda:
```java
(root, query, cb) -> cb.equal(root.get("outcome"), c.outcome())
//  root  = the AuditLog being queried     cb = CriteriaBuilder (equal, lessThan, and...)
```
`AuditLogSpecifications.matching()` adds one per filter that is **set**, then `Specification.allOf(list)` ANDs them. The repository's inherited `findAll(spec, pageable)` is overridden only to add `@EntityGraph({"user","team"})`, which JOINs both, so there are no N+1 queries.

---

## 6. Custom keywords

```
POST /api/v1/keywords {"keyword":"Project Falcon"}
   → KeywordService saves → KeywordDetector.refresh() rebuilds ONE pattern
prompt: "Status of PROJECT FALCON for jane@acme.com?"
   → AI sees: "Status of <CUSTOM_KEYWORD_1> for <EMAIL_1>?"
```
| Detail | Why |
|---|---|
| Implements `Detector` directly (not `RegexDetector`) | Its pattern changes at runtime; RegexDetector's is fixed. Polymorphism still works |
| One compiled pattern, cached | No DB query per prompt |
| `volatile Pattern` | Admin thread swaps it; request threads must see the new one immediately |
| `Pattern.quote(keyword)` | "C++" or "a.b" are literal text, not regex |
| Longest keyword first | "Project Falcon X" beats "Project Falcon" |
| `(?<!\w)…(?!\w)` | Whole words: "Falcon" ≠ "Falconry" |
| Unique index on `LOWER(keyword)` | DB enforces "Falcon" = "falcon" (409 on duplicate) |
| Handled by the `CUSTOM_KEYWORD` policy rule | Default MASK; compliance can switch it to BLOCK |

**Limitation:** with several instances only the one that handled the change refreshes immediately.

---

## 7. Bugs found in the live test

1. **Rate limit not applied.** All 5 requests passed with the limit set to 3. Setting `RATE_LIMIT_PER_MINUTE` in the shell does nothing unless `docker-compose.yml` **passes it into the container**; it wasn't listed under `environment:`. Fixed, and documented in the compose file. Unit tests couldn't catch this: it's configuration *between* systems. **Lesson:** always test the deployed thing.
2. **Ugly money in messages:** `$1.500000 of $1.0000`. The DB keeps 6 decimals for accuracy, but people want cents. Fixed with `setScale(2, HALF_UP)` for display only, and a test checks it.

---

## 8. Tests (147 total, all passing)

| New test | Proves |
|---|---|
| `TokenBucketTest` | burst up to capacity, smooth refill, never above capacity, wait time, bad capacity |
| `RateLimiterTest` | per-user limits, recovery after waiting, **exactly 10 of 50 concurrent threads allowed** |
| `BudgetServiceTest` | month start (fixed clock), under/at/over budget, 0 = unlimited, no team, NULL sum, status math, TEAM_ADMIN 404, money format |
| `KeywordDetectorTest` | whole words, case-insensitive, longest first, regex symbols literal, empty list, refresh from repository |
| `UsageServiceTest` | default range, totals, TEAM_ADMIN forced to own team, admin filter, exclusive end date, invalid ranges, NULL sums |
| `GatewayServiceTest` (+3) | rate limit stops everything (not even audited), over budget never calls AI, team recorded in audit |
| `GatewayControllerTest` (+2) | 429 + Retry-After, 429 insufficient_quota without Retry-After |
| `SecurityRulesTest` (+2) | employee 403 on usage/keywords, only ADMIN changes budgets |

**Live checks in Docker:** V3 migration; keyword masked (other letter case); duplicate keyword 409; audit filters (`userId` + `outcome`), bad date order 400; usage by TEAM / USER / MODEL and `teamId` filter (validates the JPQL on real PostgreSQL); budget status; over budget → 429 (with temporary test data, cleaned up); rate limit 3/min → requests 4 and 5 got 429 with `Retry-After: 20`; other users unaffected.

---

## 9. Try it

```powershell
$key = (Select-String -Path .env -Pattern 'pg_[A-Za-z0-9_-]+').Matches[0].Value
$h = @{ Authorization = "Bearer $key" }

Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/v1/keywords -Headers $h -ContentType 'application/json' -Body '{"keyword":"Project Falcon"}'
Invoke-RestMethod "http://localhost:8080/api/v1/usage?groupBy=USER" -Headers $h | ConvertTo-Json -Depth 5
Invoke-RestMethod "http://localhost:8080/api/v1/audit-logs?outcome=BLOCKED" -Headers $h | ConvertTo-Json -Depth 5
Invoke-RestMethod http://localhost:8080/api/v1/teams/2/budget -Headers $h
```

## 10. Exercises
1. Add `X-RateLimit-Remaining` to successful gateway responses (`TokenBucket.available()` already exists).
2. Add a `daily` budget option next to the monthly one. What changes in `BudgetService.monthStart()`?
3. Write a test proving the `KeywordDetector` result is masked by `ProtectionService` with the `CUSTOM_KEYWORD` rule set to BLOCK.
4. (Harder) Make the budget exact instead of soft. Research "optimistic locking" and `@Version`.
