# 05: Phase 2 Walkthrough: Policy Engine + Security

Phase 2 answers two questions:
1. **What should happen to each piece of sensitive data?** → the **policy engine** (ALLOW / MASK / BLOCK)
2. **Who is calling, and are they allowed to?** → **Spring Security** with API keys and roles

---

## 1. The big picture: a request's journey now

```
HTTP request  "Authorization: Bearer pg_Xb3k..."
     │
     ▼
┌─────────────────────── Spring Security filter chain ───────────────────────┐
│ ApiKeyAuthenticationFilter                                                 │
│   hash key (SHA-256) → find user by api_key_hash → active?                 │
│   yes → put AuthenticatedUser(id, email, role, teamId) in SecurityContext  │
│   no  → leave empty                                                        │
│                                                                            │
│ Authorization rules (SecurityConfig)                                       │
│   public URL?                → continue                                    │
│   not logged in?             → SecurityErrorHandler → 401 JSON             │
│   logged in, wrong role?     → SecurityErrorHandler → 403 JSON             │
└──────────────────────────────────────┬─────────────────────────────────────┘
                                       ▼
                          Controller (as before)
                                       ▼
ScanService:  detect → PolicyService.evaluate → mask → response
```

**Key idea:** security happens in *filters*, **before** any controller runs. That's why its errors need their own handler: `@RestControllerAdvice` only sees exceptions from controllers.

---

## 2. New Java and Spring concepts

| Concept | Where | Explanation |
|---|---|---|
| **Filter / filter chain** | `ApiKeyAuthenticationFilter` | Code that runs before (and after) every request, in a chain. Each filter calls `chain.doFilter()` to pass the request on |
| **`OncePerRequestFilter`** | same | Base class guaranteeing the filter runs once per request |
| **SecurityContext** | `SecurityContextHolder` | Per-request storage of "who is logged in" |
| **Authentication / principal / authorities** | filter | Principal = *who* (`AuthenticatedUser`), authorities = *what they may do* (`ROLE_ADMIN`) |
| **`@Configuration` + `@Bean`** | `SecurityConfig` | A method whose return value becomes a Spring bean |
| **Builder / fluent API** | `http.csrf(...).sessionManagement(...)` | Configure step by step by chaining method calls |
| **`@AuthenticationPrincipal`** | `UserController`, `MeController` | Spring injects the logged-in user as a method parameter |
| **`@Value("${...}")`** | `AdminBootstrap` | Inject a setting from `application.yml` / environment |
| **`ApplicationRunner`** | `AdminBootstrap` | Code that runs once after startup |
| **`SecureRandom`** | `ApiKeyService` | Unpredictable random numbers for secrets (never `Random`) |
| **`MessageDigest` (SHA-256)** | `ApiKeyService` | One-way hash function |
| **Checked exception wrapping** | `ApiKeyService.hash` | `NoSuchAlgorithmException` → `IllegalStateException` |
| **Enum `Comparable` order** | `PolicyService.evaluate` | `ALLOW < MASK < BLOCK` by declaration order, so `max()` = strictest |
| **Ternary operator** `a ? b : c` | `loadRules`, `UserResponse` | Inline if/else that returns a value |
| **`TreeSet`** | `PolicyDecision.blockingTypes` | A Set kept sorted |
| **`Locale.ROOT`** | `UserService` | Language-independent lower-casing |
| **`var`** | filter | Let the compiler infer the type |
| **Implementing two interfaces** | `SecurityErrorHandler` | One class can play two roles |
| **Soft delete** | `UserService.deactivate` | Mark inactive instead of deleting rows |
| **`@EntityGraph` / N+1 problem** | `AppUserRepository` | Load users + teams in one JOIN query |
| **`saveAndFlush` / dirty checking** | `PolicyService.updateRule` | Force the SQL UPDATE to run *now* |
| **`@MockitoBean`** | `SecurityRulesTest` | Replace a Spring bean with a Mockito mock in a test |
| **`ArgumentCaptor`** | `UserServiceTest` | Capture what was passed to a mock to inspect it |

---

## 3. The policy engine (`policy` package)

### Files
| File | Role |
|---|---|
| `PolicyService` | `evaluate(detections)` + admin `listRules()`, `updateRule()` |
| `PolicyDecision` | record: `overall` action + every detection with its action |
| `EvaluatedDetection` | record: (detection, action) |

### The rules
| Situation | Action used | Why |
|---|---|---|
| Rule exists and is enabled | the rule's action | Normal case |
| Rule exists but **disabled** | `ALLOW` | Admin switched the check off |
| **No rule** for that type | `MASK` (`DEFAULT_ACTION`) | **Fail safe:** when unsure, protect data |
| **Overall** for the prompt | the strictest single action | One card number is enough to block the whole prompt |

### Why "strictest = max()" works
```java
public enum PolicyAction { ALLOW, MASK, BLOCK }   // declaration order = strictness order
evaluated.stream().map(EvaluatedDetection::action).max(Comparator.naturalOrder())
```
Enums are `Comparable` by their position. **Design lesson:** the enum order was chosen in Phase 0 *on purpose*, and a comment there says so. Reordering it would silently break this, which is why that comment matters.

### How `/scan` uses it
1. `detect` → all findings
2. `evaluate` → each finding gets ALLOW / MASK / BLOCK
3. `mask(text, decision.detectionsToHide())`: hides **MASK and BLOCK** values (never echo a blocked secret), leaves ALLOW values in place
4. Response now has `decision`, `blockedBy` and an `action` per detection

---

## 4. API keys (`ApiKeyService`)

```
generateKey():  32 random bytes ──Base64 URL──► "pg_Xb3kQ9..."   (shown to the user ONCE)
hash(key):      "pg_Xb3k..." ──SHA-256──► "3f9a0c...e1" (64 hex chars)   (stored in DB)
login:          hash(header key) == app_users.api_key_hash ?
```

### Why hash at all?
If the database leaks, attackers get hashes, not keys. A hash can't be reversed.

### Why SHA-256 and not BCrypt? (common interview question)
| | Passwords | Our API keys |
|---|---|---|
| Who creates it | a human (often weak) | `SecureRandom`, 256 bits |
| Can an attacker guess it? | yes, from dictionaries | no: 2²⁵⁶ possibilities |
| Right hash | **slow + salted** (BCrypt) to make guessing expensive | **fast + deterministic** (SHA-256) |
| Lookup | by email, then check hash | directly `WHERE api_key_hash = ?` (indexed, unique) |

BCrypt adds a random salt, so the same key gives a different hash each time and we couldn't look it up. Slowness protects weak secrets; ours aren't weak.

### Why the `pg_` prefix?
Recognizable in logs and secret scanners, and `looksLikeKey()` rejects garbage **before** touching the database.

---

## 5. Spring Security setup

### `ApiKeyAuthenticationFilter`: identifies, never rejects
- Reads `Authorization: Bearer <key>`, hashes it and looks up the user.
- `findByApiKeyHash(...).filter(isActive).map(AuthenticatedUser::from).ifPresent(this::authenticate)`: an `Optional` pipeline. Any step that finds nothing simply skips the rest.
- **Always** calls `chain.doFilter(...)`. Rejection is the rules' job. *One class, one job.*
- **Not a `@Component`**: Spring Boot auto-registers Filter beans with the web server, so it would run twice. `SecurityConfig` creates it with `new`.

### `AuthenticatedUser`: why not store the entity?
Entities are tied to a DB session. After the session closes, a lazy field like `getTeam().getName()` throws `LazyInitializationException`. A small immutable record is safe everywhere.

### `SecurityConfig`: all rules in one table
```
URL                              EMPLOYEE  TEAM_ADMIN  COMPLIANCE  ADMIN
GET  /actuator/health            public
POST /api/v1/scan                   ✓          ✓           ✓         ✓
GET  /api/v1/me                     ✓          ✓           ✓         ✓
GET  /api/v1/teams/**                          ✓           ✓         ✓
POST /api/v1/teams                                                   ✓
/api/v1/policies/**                                        ✓         ✓
/api/v1/users/**                                                     ✓
anything else                    DENIED
```
| Setting | Why |
|---|---|
| `csrf disable` | CSRF attacks abuse *cookies* the browser sends automatically. We use a header a malicious site can't add, so CSRF doesn't apply. **Re-enable it if you ever add cookie login.** |
| `STATELESS` | No sessions. Every request carries its key, so any server can handle any request (easy scaling) |
| `formLogin / httpBasic disable` | No HTML login page or browser pop-up |
| `.anyRequest().denyAll()` | **Deny by default:** a new endpoint without a rule is locked (visible 403), never accidentally public |
| URL rules in one place (not `@PreAuthorize` on methods) | Easy to review the whole access model at a glance |

### `SecurityErrorHandler`: 401 vs 403
| Code | Meaning | When |
|---|---|---|
| **401 Unauthorized** | "I don't know who you are" | no key / wrong key / deactivated |
| **403 Forbidden** | "I know you, but you may not" | wrong role |

The same 401 message for every reason, on purpose: saying "this key exists but is deactivated" would leak information to an attacker.

### `AdminBootstrap`: the first admin
On a fresh DB nobody can create users (you need an admin key for that). On startup, if no ADMIN exists:
- If `BOOTSTRAP_ADMIN_API_KEY` is set (from your `.env`), it's used.
- Otherwise a random key is generated and printed **once** in the log.

---

## 6. User management (`UserService`)

| Rule | Implementation | Error |
|---|---|---|
| Emails are unique, case-insensitive | normalize `trim().toLowerCase(Locale.ROOT)` + `existsByEmailIgnoreCase` | 409 |
| EMPLOYEE / TEAM_ADMIN need a team | `resolveTeam()` (needs 2 fields + DB, so not an annotation) | 400 `InvalidRequestException` |
| Team must exist | `findById(...).orElseThrow` | 404 |
| Only the **hash** is stored | `setApiKeyHash(hash(key))` | (none) |
| Key shown once | `UserWithApiKeyResponse` only on create / rotate | (none) |
| Rotate key = old key dies instantly | overwrite the hash | (none) |
| No hard delete | `deactivate()` sets `active=false` (audit logs still reference the user) | (none) |
| Can't deactivate yourself | compare `id.equals(currentUserId)` | 400 |

**`Long` comparison trap:** `id == currentUserId` compares *object references*. It works for small numbers (Java caches -128..127) and silently fails above that. Always use `.equals()` for `Long`.

**N+1 problem:** listing 100 users and calling `getTeam().getName()` on each would run 1 + 100 queries. `@EntityGraph(attributePaths = "team")` makes it one JOIN query.

---

## 7. Endpoints added

| Method | URL | Who | Result |
|---|---|---|---|
| GET | `/api/v1/me` | anyone logged in | your profile |
| GET | `/api/v1/policies` | COMPLIANCE, ADMIN | all rules |
| PUT | `/api/v1/policies/{type}` | COMPLIANCE, ADMIN | `{"action":"BLOCK","enabled":true}` |
| POST | `/api/v1/users` | ADMIN | 201 + API key (once) |
| GET | `/api/v1/users`, `/api/v1/users/{id}` | ADMIN | users |
| POST | `/api/v1/users/{id}/api-key` | ADMIN | new key (once) |
| POST | `/api/v1/users/{id}/deactivate` | ADMIN | soft delete |

---

## 8. Bugs found in the live demo

1. **Stale `updatedAt`.** After `PUT /policies/CREDIT_CARD`, the response showed the old timestamp. `@PreUpdate` runs at **flush** time, which is when the transaction ends, *after* we'd built the response. Fix: `saveAndFlush(rule)` runs the UPDATE immediately. (A mock-based unit test can't catch this. Only a real database shows it, which is why Phase 6 adds integration tests with Testcontainers.)
2. **Lost admin key.** The randomly generated key lives only in the first container's log. Rebuilding the container (`docker compose up --build`) replaces it, and the log goes with it. Fix: supply the key via a git-ignored `.env` file (`BOOTSTRAP_ADMIN_API_KEY`), with a committed `.env.example` as a template. **Lesson:** container logs are temporary; secrets need a deliberate home.

---

## 9. Tests (91 total, all passing)

| New test | Proves |
|---|---|
| `PolicyServiceTest` | strictest wins, disabled = ALLOW, missing rule = MASK, empty list skips DB, update + not-found |
| `ApiKeyServiceTest` | prefix/length, 1000 keys all unique, hash deterministic, garbage rejected |
| `UserServiceTest` | only hash stored (`ArgumentCaptor`), email normalized, team rules, duplicates, self-deactivation, rotation |
| `SecurityRulesTest` | 401 (no key, unknown key, wrong scheme, deactivated), role rules (employee/compliance/admin), deny-by-default |
| `ScanControllerTest` (updated) | BLOCK + MASK + ALLOW in one flow, secrets never echoed |

**Why two web tests?** `ScanControllerTest` turns security **off** (`addFilters = false`) to test *behavior*. `SecurityRulesTest` mocks the services to test *access*. If one fails, you know exactly which side broke.

---

## 10. Try it

Your admin key is in the `.env` file. In PowerShell:

```powershell
$key = (Select-String -Path .env -Pattern 'pg_[A-Za-z0-9_-]+').Matches[0].Value
$h = @{ Authorization = "Bearer $key" }
Invoke-RestMethod http://localhost:8080/api/v1/me -Headers $h
Invoke-RestMethod http://localhost:8080/api/v1/policies -Headers $h
```

## 11. Exercises
1. Let a **TEAM_ADMIN** see only *their own team* in `GET /api/v1/teams/{id}`. Pass `@AuthenticationPrincipal AuthenticatedUser me` into the controller and compare `me.teamId()` with the id. Throw an exception if they differ. Which HTTP status fits best, 403 or 404? (Hint: 404 hides that the team exists.)
2. Add `GET /api/v1/users?role=EMPLOYEE` using `@RequestParam(required = false) Role role` and a new repository method `findByRole(Role role)`.
3. Write a test proving a **TEAM_ADMIN** gets 403 on `PUT /api/v1/policies/EMAIL`.
