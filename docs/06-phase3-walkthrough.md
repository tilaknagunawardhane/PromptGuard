# 06: Phase 3 Walkthrough: The Gateway

Phase 3 delivers the actual product: **an OpenAI-compatible endpoint that protects every request.**
A company points its tools at PromptGuard instead of OpenAI, changes one URL, and everything is protected.

```
   Employee's tool (any OpenAI client)
        │  POST /v1/chat/completions      Authorization: Bearer pg_...
        ▼
┌─────────────────────────── PromptGuard ────────────────────────────┐
│ Security filter   → who is it? (Phase 2)                           │
│ GatewayController → validate JSON (OpenAI format)                  │
│ GatewayService:                                                    │
│   ProtectionService.protect(all messages)   detect → policy → mask │
│   blocked? ──yes──► AuditService(BLOCKED) → 400 policy_violation   │
│   AiProvider.complete(MASKED messages) ──fails──► audit(FAILED)→502│
│   restore tokens in the answer                                     │
│   CostCalculator   tokens × price                                  │
│   AuditService(COMPLETED, masked prompt, tokens, cost, latency)    │
└────────────────────────────────┬───────────────────────────────────┘
        │ answer with REAL values + X-PromptGuard-* headers
        ▼
   Employee
```

**Proof from the live run:**
| | Content |
|---|---|
| Employee sent | `Customer john@acme.com (+1 555 123 4567) wants a refund. Reply to john@acme.com` |
| The AI received (audit log) | `Customer <EMAIL_1> (<PHONE_1>) wants a refund. Reply to <EMAIL_1>` |
| Employee got back | `... john@acme.com (+1 555 123 4567) ...` (restored) |

---

## 1. New Java and Spring concepts

| Concept | Where | Explanation |
|---|---|---|
| **Refactoring** | `ProtectionService` | Moved the detect→policy→mask steps out of ScanService so the gateway can reuse them. Same behavior, better structure |
| **Method overloading** | `PolicyService.evaluate(list)` / `evaluate(list, rules)` | Same name, different parameters |
| **Nested records** | `ProtectionResult.ProtectedText`, `ChatCompletionResponse.Choice` | A record inside a type, used as `Outer.Inner` |
| **Adapter pattern** | `AiProvider` + `MockAiProvider` / `OpenAiProvider` | One interface, each class adapts a different external API |
| **`@ConditionalOnProperty`** | providers | Create a bean only if a setting has a certain value. Exactly one provider exists |
| **`@ConfigurationProperties` + record** | `AiProperties` | Bind a whole YAML section into a typed object |
| **`RestClient`** | `OpenAiProvider` | Spring's fluent HTTP client: `post().uri().body().retrieve().body(X.class)` |
| **Timeouts** | `OpenAiProvider` | Never wait forever on a remote server |
| **`@JsonProperty`** | `max_tokens`, `finish_reason` | Map Java camelCase ↔ JSON snake_case |
| **`@JsonInclude(NON_NULL / NON_EMPTY)`** | request, error | Leave null/empty fields out of the JSON |
| **`List<@Valid ChatMessage>`** | `ChatCompletionRequest` | Validate every element of a list |
| **Varargs** `ChatMessage... messages` | `GatewayServiceTest.request()` | A method that takes any number of arguments |
| **`IntStream.range`** | `GatewayService` | Walk two lists side by side by index |
| **`instanceof` pattern matching** | `GatewayService` | `if (e instanceof AiProviderException p)` checks and casts in one step |
| **`System.nanoTime()`** | latency | For measuring durations (not the clock time) |
| **`BigDecimal.divide(x, scale, RoundingMode)`** | `CostCalculator` | Division must say how to round, or 1/3 throws |
| **Parameter object** | `AuditEntry` | A record instead of an 11-parameter method |
| **Generic record** `PageResponse<T>` | audit API | One class for pages of anything |
| **`getReferenceById`** | `AuditService` | A proxy with only the id: fills a foreign key without a SELECT |
| **Flyway V2** | `V2__audit_outcome.sql` | First change to an existing schema |
| **Scoped `@RestControllerAdvice` + `@Order`** | `GatewayExceptionHandler` | Error handler for one controller only, asked before the global one |
| **Response headers** | `GatewayController` | Extra info without changing the OpenAI body |

---

## 2. Files and how they connect

```
gateway/
├── GatewayController          POST /v1/chat/completions → headers + body
├── GatewayService             THE pipeline (8 steps)
├── GatewayResult              body + decision + count + auditId
├── GatewayExceptionHandler    OpenAI-format errors (400 / 502)
├── PromptBlockedException     → 400 policy_violation
├── AiProperties               typed config (provider, model, OpenAI url/key, pricing)
├── CostCalculator             tokens × price (with dated-model matching)
├── AuditService / AuditEntry  write + read the audit trail
├── dto/  ChatMessage, ChatCompletionRequest, ChatCompletionResponse   (OpenAI's exact JSON)
└── provider/
    ├── AiProvider             interface
    ├── AiResponse             our format for every provider's answer
    ├── AiProviderException    → 502
    ├── MockAiProvider         default: echoes the last user message (free, offline)
    └── OpenAiProvider         real HTTP calls (AI_PROVIDER=openai)

service/ProtectionService + ProtectionResult   shared by /scan AND the gateway
detection/MaskingContext                       shared token numbering across messages
controller/AuditController                     GET /api/v1/audit-logs
db/migration/V2__audit_outcome.sql             outcome + error_message columns
```

**Who calls whom:**
```
GatewayController.chat
 └─ GatewayService.chat
     ├─ ProtectionService.protect(texts)
     │    ├─ DetectionService.detect     (per text)
     │    ├─ PolicyService.evaluateAll   (rules loaded once)
     │    └─ MaskingContext.mask         (per text, shared numbering)
     ├─ AuditService.record              (BLOCKED → then throw)
     ├─ AiProvider.complete              (mock or OpenAI)
     ├─ ProtectionService.restore        → MaskingService.unmask
     ├─ CostCalculator.cost
     └─ AuditService.record              (COMPLETED)
```

---

## 3. Design decisions (interview material)

### Why copy OpenAI's API format exactly?
**Adoption cost = zero.** Every AI tool, SDK and script already speaks OpenAI's format. Companies change one base URL, not their code. That's the business argument for the whole product. Our extra information goes into **headers** (`X-PromptGuard-Decision`, `-Detections`, `-Audit-Id`) so the body stays identical.

### Why one `MaskingContext` per request?
A chat has many messages. Masking each separately would restart numbering, so the same person might become `<EMAIL_1>` in one message and `<EMAIL_2>` in another, or two people might share `<EMAIL_1>`. One context = consistent tokens across the whole conversation.
It has changing state, so it's **not** a Spring bean. A new one is created per request, which makes it thread-safe by design.

### Why is `GatewayService` NOT `@Transactional`? (important)
1. **Connection starvation:** an AI call can take 30+ seconds. A transaction holds a database connection the whole time. With a pool of ~10 connections, 10 slow requests freeze the entire app.
2. **Rollback would erase evidence:** blocked/failed requests end with an exception, and inside a transaction that **rolls back** the audit insert. The blocked requests are exactly what compliance wants to see.

So `AuditService.record()` has its **own short transaction**, and the slow AI call happens outside any transaction.

### Why the Adapter pattern + `@ConditionalOnProperty`?
`GatewayService` asks for **one** `AiProvider`. Exactly one bean exists, decided by `AI_PROVIDER`:
| `AI_PROVIDER` | Bean created |
|---|---|
| missing / `mock` | `MockAiProvider` (`matchIfMissing = true`: works out of the box) |
| `openai` | `OpenAiProvider` |

Adding Claude later = one new class with `havingValue = "anthropic"`. The gateway doesn't change.

### Why fail fast at startup?
`OpenAiProvider`'s constructor throws if `OPENAI_API_KEY` is missing, **so the app refuses to start** (we tested this). Better than starting "fine" and failing on the first employee's request at 9am Monday.

### Why timeouts?
Without a read timeout, a hung provider keeps one of our threads blocked forever. Enough of those, and the app stops answering everything. Connect timeout 5 s, read timeout 60 s.

### Why 400 for blocked and 502 for provider errors?
| Status | Meaning | Retry? |
|---|---|---|
| **400** policy_violation | The *request* is the problem (it contains a card number) | No: change the prompt |
| **502** Bad Gateway | The server *behind* us failed | Yes: later may work |

### Why OpenAI-format errors only for the gateway?
OpenAI client libraries read `error.message` and show it to the user. A scoped `@RestControllerAdvice(assignableTypes = GatewayController.class)` with `@Order(HIGHEST_PRECEDENCE)` uses that format for the gateway only. The admin API keeps PromptGuard's own format.

### Why "unknown cost" instead of 0?
If a model has no configured price, `CostCalculator` returns `Optional.empty()` → `cost_usd = null`. Writing `0` would make reports claim the model was free. **Unknown ≠ free.**

### Why match dated model names by longest prefix?
OpenAI answers with `gpt-4o-mini-2024-07-18`; prices are listed as `gpt-4o-mini`. Both `gpt-4o` and `gpt-4o-mini` are prefixes of that name, and the **longest** match is the right one. A test checks exactly this trap.

### What goes into the audit log, and what never does
| Stored | Never stored |
|---|---|
| masked prompt (`<EMAIL_1>`) | the raw prompt |
| outcome, decision, detection count | the token→value map |
| provider, model, tokens, cost, latency | the AI's restored answer |
| short technical error (FAILED) | exception messages from unknown errors (could contain anything) |

---

## 4. Flyway V2: changing an existing schema
```sql
ALTER TABLE audit_logs ADD COLUMN outcome VARCHAR(20) NOT NULL DEFAULT 'COMPLETED';
ALTER TABLE audit_logs ADD COLUMN error_message VARCHAR(500);
```
- **Never edit V1.** It already ran on your database, and Flyway stores its checksum, so editing it makes startup fail. Add V2.
- `DEFAULT 'COMPLETED'` fills existing rows, so `NOT NULL` is safe.
- On startup the log shows: `Migrating schema "public" to version "2 - audit outcome"`.

---

## 5. The 8 pipeline steps in `GatewayService.chat()`

| # | Step | Code | Failure |
|---|---|---|---|
| 1 | validate | `stream == true` → reject | 400 |
| 2 | protect | `protectionService.protect(contents)` | (none) |
| 3 | blocked? | `protection.isBlocked()` → audit BLOCKED → throw | 400 `policy_violation` |
| 4 | call AI | `aiProvider.complete(request.with(model, maskedMessages))` | audit FAILED → 502 |
| 5 | restore | `protectionService.restore(ai.content(), protection)` | (none) |
| 6 | cost | `costCalculator.cost(...).orElse(null)` | (none) |
| 7 | audit | `auditService.record(COMPLETED ...)` | (none) |
| 8 | respond | build `ChatCompletionResponse` | (none) |

---

## 6. Tests (113 total, all passing)

| New test | Proves |
|---|---|
| `GatewayServiceTest` | **AI never receives real values**, user gets them back, default model, cost via prefix match, same token across messages, blocked never calls AI but is audited, provider failure audited + rethrown, unknown errors wrapped without leaking their message, streaming rejected |
| `GatewayControllerTest` | 200 + headers + snake_case JSON, 400 OpenAI error with `blocked_types`, 502, validation in OpenAI format (proves `@Order`), bad role, 401 |
| `CostCalculatorTest` | exact match, longest-prefix match, unknown = empty |
| `MockAiProviderTest` | echoes the last user message, token estimate rounds up |
| `MaskingContextTest` | numbering continues across texts, separate contexts are independent |
| `PolicyServiceTest` (+1) | `evaluateAll` loads rules once for many texts |

**Live checks done in Docker:** MASK flow, BLOCK flow, streaming rejected, employee 403 on audit logs, admin reads audit logs, OpenAI provider with nothing listening → 502 + FAILED audit, OpenAI provider without a key → app refuses to start.

---

## 7. Using it

### PowerShell
```powershell
$key = (Select-String -Path .env -Pattern 'pg_[A-Za-z0-9_-]+').Matches[0].Value
$h = @{ Authorization = "Bearer $key" }
$body = '{"model":"gpt-4o-mini","messages":[{"role":"user","content":"Write a reply to john@acme.com"}]}'
Invoke-WebRequest -Method Post -Uri http://localhost:8080/v1/chat/completions -Headers $h -ContentType 'application/json' -Body $body | Select-Object StatusCode, Headers, Content
```

### Any OpenAI SDK (example: Python), the drop-in promise
```python
from openai import OpenAI
client = OpenAI(base_url="http://localhost:8080/v1", api_key="pg_...")   # the only change
reply = client.chat.completions.create(model="gpt-4o-mini",
          messages=[{"role": "user", "content": "Email john@acme.com about the refund"}])
print(reply.choices[0].message.content)
```

### Use real OpenAI
In `.env`:
```
AI_PROVIDER=openai
OPENAI_API_KEY=sk-...your company key...
```
then `docker compose up -d`. The employee only ever has their `pg_` key, **never the company's OpenAI key**. That's another security win to mention in interviews.

---

## 8. Known limitations (honest list = good interview answer)
- **No streaming** (`stream: true`). Most chat UIs use it, so it's a Phase 5/6 candidate (Server-Sent Events).
- **Text only:** image/array `content` isn't supported.
- **The AI's answer isn't scanned** for *new* sensitive data (Phase 5: response scanning).
- **401/403 on `/v1` use PromptGuard's error format**, not OpenAI's (exercise below).
- **Mock token counts are estimates** (4 chars ≈ 1 token).

## 9. Exercises
1. Make 401 errors on `/v1/**` use OpenAI's format (`{"error":{"message":...,"type":"authentication_error"}}`). *Hint:* in `SecurityErrorHandler.commence`, check `request.getRequestURI().startsWith("/v1/")`.
2. Add `GET /v1/models` returning the models that have a price configured (OpenAI clients call this to list models). Remember the security rule!
3. Add an `X-PromptGuard-Cost-Usd` response header.
