# 09: Phase 6 Walkthrough: Integration Tests, CI, API Docs, Demo

Phase 6 adds no product features. It proves the product works, keeps proving it on every change, and makes it easy to show.

| Added | File(s) | Result |
|---|---|---|
| Swagger / OpenAPI | `OpenApiConfig`, `springdoc` dependency | `/swagger-ui.html` (interactive), `/v3/api-docs` (spec) |
| Integration tests | `src/test/java/com/promptguard/it/*IT.java` | 12 tests on real PostgreSQL + Redis, all passing |
| Test runner in Docker | `integration-tests` service in `docker-compose.yml` | `docker compose run --rm integration-tests` |
| CI pipeline | `.github/workflows/ci.yml` | GitHub runs all 194 tests + Docker build on every push |
| Demo script | `scripts/demo.ps1` | The whole product in ~3 minutes, tested in PowerShell 5.1 |
| Interview guide | `docs/INTERVIEW.md` | Pitch, demo narration, decisions, bug stories, Q&A |

---

## 1. New concepts

| Concept | Where | Explanation |
|---|---|---|
| **Integration test** | `*IT.java` | Whole app + real dependencies, over real HTTP |
| **Testcontainers** | `IntegrationTestBase` | Throwaway Docker containers per test run |
| **`@ServiceConnection`** | `IntegrationTestBase.Containers` | Spring Boot connects to the container automatically |
| **`@SpringBootTest(RANDOM_PORT)`** | base class | Start the real server on a free port |
| **`TestRestTemplate`** | base class | HTTP client for tests; doesn't throw on 4xx/5xx |
| **Spring test context caching** | containers as beans | One context + one pair of containers shared by every IT class |
| **surefire vs failsafe** | `pom.xml` | `mvn test` = unit tests; `mvn verify` = + integration tests |
| **Docker outside of Docker** | `integration-tests` service | The test container drives Docker through `/var/run/docker.sock` |
| **Ryuk** | Testcontainers | A helper container that deletes test containers when the JVM exits |
| **OpenAPI / springdoc** | `OpenApiConfig` | Docs generated from code, so they can't go stale |
| **`@Operation`, `@Tag`** | `GatewayController` | Extra text for Swagger |
| **GitHub Actions** | `ci.yml` | Workflow → jobs → steps, on push/PR |
| **`permissions: contents: read`** | `ci.yml` | Least privilege for CI |
| **`concurrency` + `cancel-in-progress`** | `ci.yml` | Don't waste runs on outdated commits |
| **.NET `HttpClient` from PowerShell** | `demo.ps1` | Same behavior in PowerShell 5.1 and 7 |

---

## 2. Integration tests: what each one proves

```
IntegrationTestBase
  @SpringBootTest(RANDOM_PORT) + PostgreSQLContainer + Redis GenericContainer
  helpers: call(), chat(), newEmployee() (creates team + employee via the real API)
      │
      ├── GatewayFlowIT   (6) the product promise end to end
      ├── DatabaseIT      (4) what only real PostgreSQL can prove
      └── RedisIT         (2) what only real Redis can prove
```

| Test | Proves | Earlier bug it would have caught |
|---|---|---|
| `userGetsRealValuesWhileTheAuditShowsWhatTheAiSaw` | HTTP → mask → mock AI → restore → **audit row in PostgreSQL** with masked prompt + team snapshot | (none) |
| `cardNumberIsBlockedAndTheBlockIsAudited` | BLOCK → 400, audit search finds it, no card in DB | (none) |
| `promptInjectionIsBlocked…` | V4 rule in the real DB + trust boundary | (none) |
| `dataLeakedByTheAiIsRedacted` | Response scanning end to end | (none) |
| `realRedisCacheShares…` | MISS → HIT → HIT for Jane with her value; **scans real Redis: no `@acme.com` anywhere** | (none) |
| `securityIsEnforcedAndApiDocsArePublic` | Real filter chain 401; OpenAPI spec contains the gateway | (none) |
| `allMigrationsAppliedOnAFreshDatabase` | V1–V4 run on an empty DB; `ddl-auto=validate` passes | any migration/entity mismatch |
| `usageReportsRunTheirGroupByQueriesOnPostgres` | All 3 JPQL `GROUP BY` queries, optional filter, blocked count | JPQL errors (only visible on a real DB) |
| `teamBudgetIsEnforcedFromRealSpending` | Real `SUM` → 429; status shows 200% | (none) |
| `policyUpdateReturnsAFreshTimestamp` | `saveAndFlush` keeps `updatedAt` fresh | **Phase 2 stale-timestamp bug** |
| `luaTokenBucketRunsInRedis` | The Lua script itself (mocked in unit tests); key gets a TTL | Lua errors |
| `newKeywordProtectsTheNextPrompt` | Event → **after commit** → refresh → next prompt masked | refreshing before commit |

### Why share one Spring context?
Starting Spring + containers takes time. The containers are **beans** in a `@TestConfiguration`, and all IT classes use the same configuration, so Spring's test context cache reuses everything. Measured: first class **73 s** (pulling images + start), then **4.7 s** and **0.4 s**.

### Keeping tests independent in a shared database
- Every test creates its **own** team/employee with a random suffix (`unique()`).
- Assertions filter by that user/team (`?userId=`, `?teamId=`).
- The one test that changes a shared policy restores it in `finally`.
- The rate-limit test builds its own `RedisRateLimiter(redis, 3)` instead of changing the app's limit.

---

## 3. Running tests

| Command | Runs | Needs |
|---|---|---|
| `docker compose run --rm tests` | 182 unit tests (`mvn test`) | Docker |
| `docker compose run --rm integration-tests` | 182 unit + 12 integration (`mvn verify`) | Docker (Testcontainers starts PostgreSQL + Redis) |
| GitHub Actions | same as above + Docker image build | nothing, it runs on push |

**How Docker-in-Docker works here:** the `integration-tests` container mounts the host's Docker socket, so Testcontainers can start *sibling* containers. It reaches them through `host.docker.internal` (`TESTCONTAINERS_HOST_OVERRIDE`). On GitHub's Ubuntu runners none of this is needed: Docker is local.

---

## 4. The CI pipeline (`.github/workflows/ci.yml`)

```
push / pull request
   └── job "test"   (ubuntu-latest)
         checkout → Java 21 (+ Maven cache) → mvn -B verify → (on failure) upload test reports
   └── job "docker" (needs: test)
         checkout → docker build
```
- **Why CI?** "It works on my machine" isn't proof. Every push is tested on a clean machine, so a broken commit is caught in minutes, not in the interview.
- The README badge shows green/red for the latest run.
- **Not verified here:** GitHub Actions only runs on GitHub. After you push, open the repo's **Actions** tab to watch the first run.

---

## 5. Swagger
- Open `http://localhost:8080/swagger-ui.html` → **Authorize** → paste a `pg_...` key → **Try it out** on any endpoint.
- `persist-authorization: true` keeps the key after a page reload.
- Public in dev; production can switch it off with `SWAGGER_ENABLED=false` (passed through compose, the Phase 4 lesson).

---

## 6. The demo script
`scripts/demo.ps1` creates a fresh team + employee each run (so it never depends on old data), then shows: masking, blocking, injection + trust boundary, response scanning, cache with two customers, budget/usage/providers. Details in [INTERVIEW.md](INTERVIEW.md).

Notes:
- **ASCII only:** Windows PowerShell 5.1 reads scripts without a BOM as ANSI, so non-ASCII characters would be garbled.
- **HttpClient instead of Invoke-WebRequest:** PowerShell 5.1 throws on 4xx and hides the body; the demo *wants* to show 400 responses.
- Small fix found while running it: money printed as `$0.000000`. The script now formats to cents (the API keeps full precision for programs).
- Each run leaves a "Demo HHmmss" team and user in your local database. That's harmless; `docker compose down -v` resets everything.

---

## 7. Exercises
1. Add an integration test: a TEAM_ADMIN gets 404 for another team's budget (real security + real DB).
2. Add a CI step that fails the build if test coverage drops below 70% (research the JaCoCo Maven plugin).
3. Add `@Tag` annotations to the admin controllers so Swagger groups them nicely ("Users", "Policies", "Reports").
