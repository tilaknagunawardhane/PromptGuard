# 01: Java Basics You Need for This Project

Only the parts of Java that PromptGuard actually uses, each with an example from the project.
Read top to bottom once, then come back when a word confuses you.

---

## 1. How Java runs

```
TeamService.java  ──(javac compiles)──►  TeamService.class (bytecode)  ──(JVM runs)──►  program
```
- You write `.java` files. The compiler turns them into **bytecode**. The **JVM** (Java Virtual Machine) runs it.
- That's why Java runs anywhere: Windows, Linux, inside Docker.
- **Maven** (`pom.xml`) is the build tool. It downloads libraries ("dependencies"), compiles, runs tests and packages everything into one `.jar` file.
- **JDK** = compiler + JVM (needed to *build*). **JRE** = JVM only (enough to *run*). Our Dockerfile uses the JDK to build and the smaller JRE to run.

---

## 2. Every program starts at `main`

```java
public class PromptGuardApplication {
    public static void main(String[] args) {
        SpringApplication.run(PromptGuardApplication.class, args);
    }
}
```
- `public`: visible to everyone.
- `static`: belongs to the class itself, so Java can call it without creating an object first.
- `void`: returns nothing.
- `String[] args`: command-line arguments (an array of strings).

---

## 3. Data types

### Primitive types (simple values, lowercase)
| Type | Holds | Example |
|---|---|---|
| `int` | whole number (±2 billion) | `int count = 5;` |
| `long` | big whole number | `long latencyMs = 1200L;` |
| `double` | decimal (approximate!) | `double ratio = 0.75;` |
| `boolean` | `true` / `false` | `boolean enabled = true;` |
| `char` | one character | `char c = 'A';` |

### Reference types (objects, Capitalized)
| Type | Holds | Used in PromptGuard for |
|---|---|---|
| `String` | text | names, emails, prompts |
| `Long` / `Integer` / `Boolean` | "boxed" primitives (can be `null`) | entity IDs (`Long id`): `null` before saving |
| `BigDecimal` | **exact** decimal | **money** (`monthlyBudgetUsd`, `costUsd`) |
| `Instant` | a moment in time (UTC) | `createdAt` |
| `List<T>` | ordered collection | list of teams |
| `Map<K,V>` | key → value lookup | token map `<EMAIL_1>` → `john@acme.com` (Phase 1) |
| `Optional<T>` | "maybe a value, maybe not" | `findById()` result |

**Why `BigDecimal` for money?**
```java
System.out.println(0.1 + 0.2);                                         // 0.30000000000000004 ✗
System.out.println(new BigDecimal("0.1").add(new BigDecimal("0.2")));  // 0.3 ✓
```

**Why `Long` (capital L) for IDs instead of `long`?** A `long` can't be `null`, so it would be `0`. Before a row is saved it has **no** ID yet, and `null` says that honestly.

---

## 4. Classes and objects

A **class** is a blueprint. An **object** is one thing built from it.

```java
public class Team {                       // blueprint
    private Long id;                      // fields = data each object holds
    private String name;

    public Team(String name) {            // constructor = how to build one
        this.name = name;                 // "this" = the object being built
    }

    public String getName() {             // method = something it can do
        return name;
    }
}

Team eng = new Team("Engineering");       // object #1
Team sales = new Team("Sales");           // object #2
eng.getName();                            // "Engineering"
```

### Access modifiers
| Keyword | Who can see it |
|---|---|
| `public` | everyone |
| `private` | only code inside the same class |
| `protected` | same package + subclasses |
| *(nothing)* | same package only |

**Encapsulation:** fields are `private`. Others go through methods (getters/setters). The class controls its own data. For example, `Team` has no `setId()`, because only the database should set IDs.

### `final`
```java
private final TeamRepository teamRepository;   // must be set once (in constructor), can never change
```
We use `final` for dependencies so they can't be accidentally replaced.

---

## 5. Methods

```java
public TeamResponse getTeam(Long id) { ... }
//  │      │          │       │
//  │      │          │       └─ parameter (input) with its type
//  │      │          └─ method name
//  │      └─ return type (output)
//  └─ access modifier
```

---

## 6. Interfaces: a contract

An **interface** lists methods *without* writing their bodies. Any class that `implements` it must provide them.

```java
public interface Detector {                 // Phase 1
    List<Detection> detect(String text);
}

public class EmailDetector implements Detector {
    public List<Detection> detect(String text) { /* email regex */ }
}
public class CreditCardDetector implements Detector {
    public List<Detection> detect(String text) { /* card regex + Luhn */ }
}
```
**Polymorphism:** code can work with `Detector` without caring which kind it is:
```java
for (Detector d : allDetectors) {
    results.addAll(d.detect(prompt));       // each one behaves differently
}
```
Adding a new detector = adding a new class. Nothing else changes. (This is the **Strategy pattern**.)

**Interfaces in Phase 0:** `TeamRepository extends JpaRepository<Team, Long>`. We write *only* the interface, and Spring generates the class that implements it.

---

## 7. Generics: `<T>`

The `<...>` says *what type is inside*:
```java
List<Team> teams;                 // a list that can only hold Team objects
Optional<Team> maybeTeam;         // maybe a Team
JpaRepository<Team, Long>         // a repository for Team entities whose ID type is Long
Map<String, String> tokens;       // String keys → String values
```
The compiler then stops you from putting the wrong thing in. Mistakes are caught *before* running.

---

## 8. Enums: a fixed set of choices

```java
public enum PolicyAction { ALLOW, MASK, BLOCK }

PolicyAction a = PolicyAction.MASK;
```
Better than strings (`"mask"`, `"Mask"`, `"MASKK"`?), because the compiler only allows the listed values.

---

## 9. Records: tiny immutable data classes (Java 16+)

```java
public record TeamResponse(Long id, String name, BigDecimal monthlyBudgetUsd, Instant createdAt) { }
```
That one line automatically gives you: a constructor, getters (`response.name()`, *not* `getName()`), `equals()`, `hashCode()`, `toString()`. All fields are `final`, so the record can't change after creation.

**We use records for DTOs** because a request/response is just data and should never change.
**We don't use records for entities**, because JPA needs to create an empty object and fill it in, which records don't allow.

---

## 10. `null` and `Optional`

`null` = "no object". Calling a method on it crashes with **`NullPointerException`** (NPE), Java's most famous bug.

`Optional` makes "might be missing" explicit:
```java
Optional<Team> result = teamRepository.findById(99L);

Team team = result.orElseThrow(() -> new ResourceNotFoundException("Team", 99L));
//                              └─ lambda: "if empty, run this to create the exception"
```

---

## 11. Lambdas and method references

A **lambda** is a short, unnamed function you can pass around:
```java
(x) -> x * 2                                         // takes x, returns x * 2
() -> new ResourceNotFoundException("Team", id)     // takes nothing, returns an exception
```
A **method reference** is an even shorter lambda that just calls an existing method:
```java
teams.stream().map(this::toResponse)       // same as: .map(team -> this.toResponse(team))
```

---

## 12. Streams: process collections step by step

```java
List<TeamResponse> responses = teamRepository.findAll()   // List<Team>
        .stream()                                          // turn into a pipeline
        .map(this::toResponse)                             // Team → TeamResponse, one by one
        .toList();                                         // collect back into a List
```
Same as:
```java
List<TeamResponse> responses = new ArrayList<>();
for (Team t : teamRepository.findAll()) {
    responses.add(toResponse(t));
}
```

---

## 13. Exceptions

An **exception** is an object describing an error. `throw` sends it up the call chain until something `catch`es it.

```java
try {
    riskyThing();
} catch (ResourceNotFoundException e) {
    // handle it
} finally {
    // always runs (cleanup)
}
```

### Two kinds
| Kind | Extends | Must you handle/declare it? | Example |
|---|---|---|---|
| **Checked** | `Exception` | **Yes**, compiler forces `try/catch` or `throws` | `IOException` |
| **Unchecked** | `RuntimeException` | No | `NullPointerException`, our custom ones |

**Our custom exceptions extend `RuntimeException`.** Otherwise every method between the service and the controller would need `throws ...` in its signature. Spring's `GlobalExceptionHandler` catches them centrally instead.

```java
public class ResourceNotFoundException extends RuntimeException {
    public ResourceNotFoundException(String resource, Object id) {
        super(resource + " with id " + id + " not found");   // super = call parent's constructor
    }
}
```

**Inheritance (`extends`):** `ResourceNotFoundException` *is a* `RuntimeException`. It gets all of the parent's behavior (message, stack trace) for free. A class can extend only **one** class but implement **many** interfaces.

---

## 14. Annotations: labels that tools read

`@Something` adds information that the compiler or Spring reads.

| Annotation | Meaning |
|---|---|
| `@SpringBootApplication` | "This is the app. Scan this package for components." |
| `@RestController` | "This class handles HTTP requests and returns JSON." |
| `@RequestMapping("/api/v1/teams")` | Base URL for every method in the class |
| `@GetMapping` / `@PostMapping` | Handles GET / POST requests |
| `@PathVariable` | Take a value from the URL (`/teams/{id}`) |
| `@RequestBody` | Convert the JSON body into a Java object |
| `@Valid` | Run validation rules on that object |
| `@Service` | "Business logic bean, create one" |
| `@Repository` | "Database access bean" |
| `@Transactional` | "Run this method in one DB transaction: all or nothing" |
| `@Entity` / `@Table` | "This class is a database table" |
| `@Id` / `@GeneratedValue` | Primary key, generated by the DB |
| `@Column` | Column details (name, nullable, length) |
| `@ManyToOne` / `@JoinColumn` | Relationship to another table (foreign key) |
| `@Enumerated(EnumType.STRING)` | Store enum as text |
| `@NotBlank`, `@Email`, `@Size`, `@PositiveOrZero` | Validation rules |
| `@RestControllerAdvice` / `@ExceptionHandler` | Central error handling |
| `@Override` | "I'm replacing a parent/interface method." Compiler checks it |

---

## 15. Packages and imports

```java
package com.promptguard.service;              // where this file lives (folder path)

import com.promptguard.entity.Team;           // use a class from another package
import java.util.List;
```
Convention: reversed domain name + project name (`com.promptguard`).

---

## 16. `equals()` vs `==`

```java
String a = new String("hi");
String b = new String("hi");
a == b         // false: are they the SAME object in memory?
a.equals(b)    // true:  do they have the same CONTENT?
```
**Always use `.equals()` to compare objects.** `==` is only for primitives (`int`, `boolean`...).

---

## 17. Glossary of the tools we use

| Tool | What it is |
|---|---|
| **Spring Boot** | Framework that sets up a web server, database connection, JSON etc. with almost no config |
| **Spring Web** | HTTP/REST support (controllers) |
| **Spring Data JPA** | Writes database code for you from repository interfaces |
| **Hibernate** | The engine under JPA. It turns Java objects into SQL |
| **Jackson** | Converts Java objects ↔ JSON |
| **Bean Validation** | `@NotBlank` and similar rules |
| **Flyway** | Runs versioned SQL files to create/upgrade the database schema |
| **PostgreSQL** | The database |
| **Maven** | Build tool + dependency manager (`pom.xml`) |
| **Docker** | Runs apps in isolated "containers" so you don't install them on your laptop |
| **JUnit 5** | Testing framework |
