# 04: Phase 1 Walkthrough: The Detection Engine

Phase 1 builds the heart of PromptGuard: **find sensitive data in any text, replace it with tokens, and put it back later.**

```
"Email john@acme.com, card 4111 1111 1111 1111"
                    │ DetectionService (5 detectors)
                    ▼
[EMAIL 6–19], [CREDIT_CARD 26–45]
                    │ MaskingService.mask()
                    ▼
"Email <EMAIL_1>, card <CREDIT_CARD_1>"   +   { <EMAIL_1> → john@acme.com, ... }  (secret, in memory only)
                    │ (Phase 3: sent to the AI, AI answers using the tokens)
                    ▼ MaskingService.unmask()
"I've emailed john@acme.com ..."
```

---

## 1. New Java concepts in this phase

| Concept | Where | One-line explanation |
|---|---|---|
| **Interface as a contract** | `Detector` | "Anything that can `detect(text)` and say its `type()`" |
| **Abstract class** | `RegexDetector` | A half-finished class: shared code here, subclasses fill in the rest. Can't be `new`-ed |
| **Inheritance** (`extends`) | `EmailDetector extends RegexDetector` | Gets `detect()` for free, only supplies its regex |
| **`super(...)`** | detector constructors | Calls the parent class's constructor |
| **`protected`** | `RegexDetector` constructor, `isValid()` | Visible to subclasses only |
| **`final` method** | `RegexDetector.detect()` | Subclasses can't override it, so the algorithm is locked |
| **`@Override`** | `isValid()` in Card/Phone | "I'm replacing the parent's version." The compiler checks the name matches |
| **Regex** (`Pattern`, `Matcher`) | all detectors | A mini-language for describing text shapes |
| **`static final` constants** | `private static final Pattern EMAIL` | Created once per class, shared, never changes |
| **Record compact constructor** | `Detection` | Validation that runs before fields are set |
| **Overriding `toString()`** | `Detection`, `MaskingResult` | Hide secret values from logs |
| **`StringBuilder`** | `MaskingService.mask` | Efficiently build a String piece by piece |
| **`HashMap`, `LinkedHashMap`, `EnumMap`** | `MaskingService` | Different maps for different needs (below) |
| **`computeIfAbsent`, `merge`** | `MaskingService` | "Get or create" and "add to a counter" in one call |
| **`Comparator` chaining** | `DetectionService` | Sort by length, then by priority |
| **Switch expression** | `DetectionService.priority` | `switch` that returns a value; compiler checks all enum cases |
| **Streams: `anyMatch`, `groupingBy`, `counting`** | `DetectionService`, `ScanService` | Ask questions of collections / count per group |
| **`char` arithmetic** | `passesLuhn` | `'7' - '0'` = `7` (chars are numbers underneath) |
| **Anonymous class** | `DetectionServiceTest.fixed()` | A one-off class with no name, defined inline |
| **Parameterized tests** | detector tests | One test method run with many inputs |
| **Text blocks** `"""..."""` | `ScanControllerTest` | Multi-line strings without escaping |
| **Injecting `List<Interface>`** | `DetectionService` constructor | Spring passes in every bean that implements it |

---

## 2. Files and how they connect

```
detection/
├── Detector.java            interface: type() + detect(text)
├── RegexDetector.java       abstract class implements Detector: the regex loop (written once)
├── detectors/
│   ├── EmailDetector        extends RegexDetector: just a pattern
│   ├── PhoneDetector        extends RegexDetector: pattern + isValid(digit count)
│   ├── CreditCardDetector   extends RegexDetector: pattern + isValid(Luhn)
│   ├── ApiKeyDetector       extends RegexDetector: pattern (6 key formats joined with |)
│   └── NationalIdDetector   extends RegexDetector: pattern (US SSN)
├── Detection.java           record: one finding (type, start, end, value)
├── DetectionService.java    runs all detectors, removes overlaps, sorts
├── MaskedSpan.java          record: where + which token (no secret)
├── MaskingResult.java       record: maskedText + tokenToValue (secret) + spans
└── MaskingService.java      mask() and unmask()

service/ScanService.java     detect → mask → build ScanResponse
controller/ScanController    POST /api/v1/scan
dto/ScanRequest, ScanResponse
```

**Class hierarchy:**
```
           «interface» Detector
                   ▲ implements
         «abstract» RegexDetector
      ▲        ▲        ▲        ▲        ▲   extends
   Email    Phone   CreditCard  ApiKey  NationalId
```

**Who calls whom for `POST /api/v1/scan`:**
```
ScanController.scan(request)
  └─ ScanService.scan(text)
       ├─ DetectionService.detect(text)
       │    └─ for each Detector: detector.detect(text)  → RegexDetector.detect → isValid()
       │    └─ sort, remove overlaps, sort by start      → List<Detection>
       ├─ MaskingService.mask(text, detections)          → MaskingResult
       └─ build ScanResponse (WITHOUT tokenToValue)      → JSON
```

---

## 3. Design decisions (the "why", good interview material)

### Why an interface + one class per detector? (Strategy pattern)
- **Open/Closed principle:** the system is *open* for extension (add a class) and *closed* for modification (no existing code changes). Adding `IbanDetector` tomorrow = one new file with `@Component`.
- Each detector is tiny and tested on its own.

### Why an abstract base class? (Template Method pattern)
All 5 detectors do the same loop: *match → validate → collect*. Writing it 5 times means 5 places to fix a bug. `RegexDetector.detect()` is the **template**, and `isValid()` is the **hook** that card/phone override.
`detect()` is `final`, so no subclass can break the loop by accident.

### Why does `DetectionService` remove overlaps?
Two detectors may claim the same characters. If both were masked, the token positions would be nonsense and the text corrupted. Rule: **longer match wins, then higher priority**. The greedy algorithm: sort best-first, accept each candidate only if it doesn't overlap something already accepted.

### Why does the same value get the same token?
`"john@acme.com wrote to john@acme.com"` becomes `<EMAIL_1> wrote to <EMAIL_1>`, so the AI can still tell it's the same person. With different tokens, the AI's answer would be confusing.

### Why the three different maps?
| Map | Used for | Why this type |
|---|---|---|
| `HashMap valueToToken` | "have I seen this value?" | Fastest lookup, order doesn't matter |
| `LinkedHashMap tokenToValue` | the result returned | Keeps insertion order: `<EMAIL_1>` before `<EMAIL_2>` |
| `EnumMap counters` | next number per type | Optimized for enum keys (internally just an array) |

### Why scan for tokens ONCE in `unmask()`?
A loop of `text.replace(token, value)` for each token has a subtle bug. If a restored value contains something shaped like a token, a later loop pass would replace inside it. One regex pass over the original text never revisits restored text. `Matcher.quoteReplacement` makes values containing `$` or `\` safe.

### Why are `toString()` methods overridden?
A record's automatic `toString()` prints every field. One innocent `log.debug("found {}", detection)` would write a card number into log files, which is the exact leak PromptGuard exists to prevent. Now it prints `value=***`. A test checks this.

### Why doesn't `/scan` return the original values?
The client already has them, and API responses often end up in logs, proxies and browser dev tools. Return the **minimum** needed.

### Why compile `Pattern`s as `static final`?
Compiling a regex is slow, while using a compiled one is fast. A `Pattern` is immutable and thread-safe, so one copy is shared by all requests. A `Matcher` has state, so a new one is created per call.

### Stateless services = thread-safe
Spring creates ONE `MaskingService` shared by every request thread at the same time. It has no changing fields: all data lives in local variables, so threads can't interfere with each other. **Rule: Spring beans should be stateless.**

---

## 4. Regex crash course (enough to read our patterns)

| Syntax | Meaning | Example |
|---|---|---|
| `\d` | any digit | `\d{3}` = 3 digits |
| `\w` | letter, digit or `_` | |
| `[A-Za-z]` | any one of these characters | |
| `+` | 1 or more | `\d+` |
| `*` | 0 or more | |
| `?` | optional (0 or 1) | `\(?` = optional `(` |
| `{2,5}` | between 2 and 5 times | |
| `\b` | word boundary (edge of a word) | `\bsk-` won't match inside `ask-` |
| `(?: ... )` | group (no capture) | `(?:\d[ -]?){12,18}` |
| `a\|b` | a OR b | |
| `(?! ... )` | negative lookahead: next chars must NOT be... | `(?!000)\d{3}` |
| `(?<! ... )` | negative lookbehind: previous chars must NOT be... | `(?<!\d)` = not right after a digit |
| `\.` `\(` `\+` | literal `.` `(` `+` (escaped) | |

In Java strings every `\` is doubled: regex `\d` is written `"\\d"`.

---

## 5. The Luhn algorithm (used in `CreditCardDetector`)

Check `4539 1488 0343 6467`. From the right, double every second digit (subtract 9 if over 9), then add everything:

```
digits:     4  5  3  9  1  4  8  8  0  3  4  3  6  4  6  7
double?     ✓     ✓     ✓     ✓     ✓     ✓     ✓     ✓
result:     8  5  6  9  2  4  7  8  0  3  8  3  3  4  3  7   → sum = 80
80 % 10 == 0  → valid ✓
```

**Known limitation (found by our own test!):** about 1 in 10 random numbers pass Luhn by chance. The invoice number `2026112800001` passes and would be flagged. Luhn removes ~90% of false positives, not all. Being honest about trade-offs is a strong interview point.

---

## 6. Two bugs found while building (and how tests caught them)

1. **Luhn coincidence:** a test expected `2026112800001` to be ignored, but it passes Luhn. The test data was wrong, not the code. We fixed the test and documented the limitation.
2. **Phone swallowed `)`:** the manual demo showed `(john@acme.com, +1 555 123 4567).` becoming `(<EMAIL_1>, <PHONE_1>.`, so the `)` vanished. The regex allowed `\)?` after any digit group. The fix: brackets only as a pair, `(?:\(\d{1,4}\)|\d{1,4})`. A **regression test** (`doesNotSwallowClosingBracketOfSentence`) ensures it never comes back.

This is normal development: **write tests, try it for real, and turn every bug into a test.**

---

## 7. Tests (64 total, all passing)

| Test class | What it proves |
|---|---|
| `EmailDetectorTest` | valid formats found, look-alikes ignored, positions correct |
| `PhoneDetectorTest` | international + local formats, false positives ignored, `)` regression |
| `CreditCardDetectorTest` | test card numbers found, Luhn failures ignored, Luhn algorithm itself |
| `ApiKeyDetectorTest` | OpenAI/AWS/GitHub/private-key found, look-alikes ignored |
| `NationalIdDetectorTest` | valid SSN found, never-issued ranges ignored |
| `DetectionServiceTest` | overlap rules (fake detectors) + all real detectors on a mixed prompt |
| `MaskingServiceTest` | numbering, same value → same token, round trip, `$` safety, `<EMAIL_1>` vs `<EMAIL_10>`, no secrets in `toString` |
| `ScanControllerTest` | full HTTP request → JSON, secrets never echoed, 400 on blank text |

**Why fake API keys are split (`"AKIA" + "..."`):** GitHub scans pushed code for secrets. A complete-looking key in a file can block your push.

---

## 8. Try it

```powershell
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/v1/scan -ContentType 'application/json' -Body '{"text":"Hi, I am John (john@acme.com, +1 555 123 4567). My card 4111 1111 1111 1111 was charged twice."}' | ConvertTo-Json -Depth 5
```

## 9. Exercises
1. **Add your country's national ID format** to `NationalIdDetector` as another `|` alternative, plus tests.
2. **Add an `IbanDetector`** (bank account numbers like `GB82 WEST 1234 5698 7654 32`). Add `IBAN` to `DetectorType`, then try compiling. The switch in `DetectionService.priority()` will **fail to compile** until you add a case. That's the switch expression protecting you.
3. Write a test proving that an email *inside* an API-key-like string is not double-masked.
