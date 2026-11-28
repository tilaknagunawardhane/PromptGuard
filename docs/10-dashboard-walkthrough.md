# 10: Dashboard Walkthrough: Login + Admin UI

PromptGuard now has a web dashboard at **http://localhost:8080** (redirects to `/dashboard/`).

| Tab | Who | What |
|---|---|---|
| Overview | everyone | role card; requests + AI spend this month; team budget bars; AI provider circuits (admin) |
| Try a prompt | everyone | `/api/v1/scan` with highlighted tokens: see what the AI would receive, nothing sent |
| Audit log | compliance, admin | filters (outcome, decision, user, dates), pagination, masked prompts, cache hits, redactions |
| Usage | team admin (own team), compliance, admin | group by team / user / model, date range, cost bars, totals |
| Policies | compliance, admin | change ALLOW / MASK / BLOCK per data type, enable/disable |
| Keywords | compliance, admin | add / delete custom keywords |
| Users | admin | create users (API key shown once), issue new keys, deactivate |
| Account | everyone | profile, session expiry, change password |

**Sign in:** `admin@promptguard.local` + the `BOOTSTRAP_ADMIN_PASSWORD` from your `.env`. Change it in the Account tab afterwards.

---

## 1. How login works

```
Browser                               PromptGuard                         PostgreSQL
  │ POST /api/v1/auth/login            │
  │ {email, password} ───────────────► │ LoginAttemptLimiter: ≤5/min per email (else 429)
  │                                    │ find user, BCrypt.matches (ALWAYS, even if unknown email)
  │                                    │ ok → token "pgs_" + 256 random bits
  │                                    │ store SHA-256(token), expires in 8 h ─────────────► user_sessions
  │ ◄── {token, expiresAt, user}       │
  │ sessionStorage = token             │
  │                                    │
  │ GET /api/v1/usage                  │
  │ Authorization: Bearer pgs_... ───► │ filter: "pgs_" → SessionService.authenticate
  │                                    │   hash → join fetch session+user → not expired? active?
  │ ◄── data (same role rules as keys) │
  │                                    │
  │ POST /api/v1/auth/logout ────────► │ delete row → token dead immediately
```

### First password for other users
A new user gets an API key from the admin, then sets a password **once** with it:
```http
PUT /api/v1/me/password
Authorization: Bearer pg_...
{"newPassword": "at-least-10-characters"}
```
Changing an existing password requires `currentPassword` too, so someone at an unlocked laptop can't take over the account.

---

## 2. New concepts (and interview topics)

| Concept | Where | Explanation |
|---|---|---|
| **BCrypt** | `PasswordConfig` | Slow (cost 12, ~0.2 s) + salted: guessing stolen hashes is impractical |
| **BCrypt's 72-byte limit** | `ChangePasswordRequest`, `AuthService` | Longer passwords are silently truncated by BCrypt, so we refuse them. Counted in **bytes** (é = 2 bytes) |
| **Opaque session tokens vs JWT** | `SessionService`, `UserSession` | DB sessions can be revoked instantly (logout, stolen laptop); JWTs stay valid until they expire |
| **Timing attack** | `AuthService.login` | BCrypt runs even for unknown emails (dummy hash), so response time doesn't reveal which emails exist |
| **User enumeration** | `InvalidCredentialsException` | One message for every failure reason |
| **Brute-force throttling** | `LoginAttemptLimiter` | Token bucket (from Phase 4) per email: 5 attempts/minute → 429 + Retry-After |
| **Unbounded-memory DoS** | `forgetIdleEmails()` | Attackers could fill the map with random emails; idle entries are removed every 10 min |
| **`@Scheduled` + `@EnableScheduling`** | `SessionService`, `SchedulingConfig` | Background jobs: delete expired sessions hourly |
| **`@Modifying` bulk delete** | `UserSessionRepository.deleteExpired` | One `DELETE ... WHERE` instead of load-then-delete each row |
| **`join fetch`** | `findWithUserByTokenHash` | Load session + user together (the filter has no open transaction) |
| **`ON DELETE CASCADE`** | V5 migration | Deleting a user deletes their sessions |
| **Content-Security-Policy** | `SecurityConfig.DASHBOARD_CSP` | Browser runs only `app.js` from our server: injected scripts can't execute |
| **`X-Frame-Options: DENY` / `frame-ancestors 'none'`** | `SecurityConfig` | No embedding in other sites (clickjacking) |
| **XSS-safe DOM building** | `el()` in `app.js` | Server data inserted as text nodes, never `innerHTML` |
| **Header token instead of cookie** | `app.js` + CSRF note | No cookie → no CSRF; trade-off: token readable by JS (mitigated by CSP) |
| **`sessionStorage`** | `app.js` | Cleared when the tab closes (safer than `localStorage`) |
| **View controllers** | `WebConfig` | `/` → `/dashboard/` without writing a controller class |
| **Static resources** | `src/main/resources/static/` | Spring Boot serves files as-is: no build tools needed |
| **`hashchange` event** | `app.js` | Back/forward and `#tab` URLs switch tabs without reloading |

---

## 3. Design decisions

### Why session tokens in a header, not a cookie?
| | HttpOnly cookie | Header token (our choice) |
|---|---|---|
| Readable by page JavaScript (XSS risk) | no | yes, mitigated by a strict CSP + text-only DOM |
| Sent automatically by the browser (CSRF risk) | **yes**: needs CSRF tokens | no: CSRF can't happen |
| Same mechanism as API keys | no | **yes**: one auth filter, one set of role rules |

Both are valid. Ours keeps the whole system on one simple model. If you switched to cookies, you **must** turn CSRF protection back on.

### Why a database session instead of a JWT?
A JWT is self-contained: the server doesn't store it, so logout can't really revoke it until it expires. A row in `user_sessions` is deleted on logout and stops working **immediately** (verified in the browser: the old token returned 401 right after "Sign out"). Cost: one indexed lookup per request.

### Why are the tabs hidden by role if the API checks anyway?
Hiding is **convenience**, not security. A user could call any URL by hand; the API's role rules and data-level checks (Phase 2 + 4) are what protect data. The UI simply doesn't show buttons that would fail.

### Why plain JavaScript and no framework?
This is a Java project. The dashboard is ~600 lines with no npm, no build step, nothing to install. It's served straight from the jar. For a bigger UI, React/Vue would be the next step.

---

## 4. Tests

| Test | Proves |
|---|---|
| `AuthServiceTest` (7) | correct login, wrong password, **BCrypt runs for unknown emails**, no password / deactivated, 6th attempt throttled (case-insensitive), password change rules, **72-byte limit with é** |
| `SessionServiceTest` (5) | only the hash stored, 8-hour expiry, expired/deactivated rejected, `pg_` tokens never looked up as sessions, cleanup |
| `LoginAttemptLimiterTest` (2) | 5/min per email, idle emails forgotten (memory safety) |
| `SecurityRulesTest` (+1) | a session token gets exactly the same role rules as an API key |
| `DashboardAuthIT` (4) | real flow: set password with API key → login → use token for API **and gateway** → logout → 401; identical errors for wrong password / unknown email; brute force → 429; dashboard served with CSP and no inline handlers |
| `DatabaseIT` (updated) | V5 migration applied |

**213 tests:** 197 unit + 16 integration, all passing.

**Checked in a real browser:** login, Overview (budgets, providers), Try a prompt, Audit log, Users, Policies, Usage, no console errors (so the CSP blocks nothing we need), session survives a reload, Sign out → old token 401.

### Found while building
- A web test broke because `MeController` gained a dependency: test slices need every collaborator mocked.
- The "no inline handlers" check failed on the page's own **HTML comment** that mentioned `onclick=`; the comment was reworded, the strict check stayed.
- In a narrow window the tab bar scrolled, so it wraps now.
- Typing `#audit` in the URL didn't switch tabs (no reload happens, so a `hashchange` listener was added). Back/forward now work too.

---

## 5. Exercises
1. Show a "last login" time on the Account tab (needs a column + migration V6).
2. Add "Sign out everywhere": delete **all** of a user's sessions (`@Modifying` delete by user id).
3. Move `LoginAttemptLimiter` to Redis, like the gateway rate limiter.
4. Let an EMPLOYEE see their own usage on the Overview (careful: data-level authorization!).
