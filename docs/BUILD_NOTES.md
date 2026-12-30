# BMS build notes: what we built, step by step, and why

A BookMyShow-style backend in Java + Spring Boot, built to learn backend engineering.
This file covers everything up to **Stage 4E: bookings (31 Dec 2026)**, the end of Stage 4. Each step says **what**, **why**, **how** and the **tradeoffs**, with links to the code.
Words in **[Topic: ...]** are things worth learning separately.

**Contents:**

| § | Stage | Main ideas |
|---|---|---|
| 1 | Setup | JDK, Spring Initializr, Maven |
| 2 | Stage 1 | app start, beans, dependency injection, `GET /health` |
| 3–7 | Stage 2A | layers, DTOs, records, repository interface, errors, REST status codes |
| 8 | Stage 2B part 1 | Bean Validation, `@Valid`, all errors at once |
| 9 | Stage 2B part 2, step A | Shows API, nested URLs, `LocalDateTime`, `BigDecimal` |
| 10 | Stage 2B part 2, step B | 409 rules, clash check, cleaning buffer, `ShowClashChecker` |
| 11 | Stage 3A | Docker Postgres, JPA/Hibernate, Flyway, secrets |
| 12 | Stage 3B | foreign keys, indexes, `@ManyToOne` LAZY, N+1, `@EntityGraph` |
| 13 | Stage 3C | `@Transactional`, rollback, proxies, dirty checking, isolation |
| 14 | Stage 4A | theatres + screens, data migration, transactional DDL, streams |
| 15 | Stage 4B | seat layouts, enum `STRING`, SEQUENCE ids + JDBC batching, JPQL, `groupingBy` |
| 16 | Stage 4C | prices per seat type, `@ElementCollection` map, collection snapshots, migration safety check |
| 17 | Stage 4D | theatre time zones, local time + zone vs instant, DST gaps, `Clock` bean |
| 18 | Stage 4E | bookings, unique seat per show, composite FK, price snapshot, `@OneToMany` cascade |
| 19 | Next | |

---

## 0. The plan (where we are)

| Stage | What | Status |
|---|---|---|
| 1 | Project skeleton + `GET /health` | ✅ |
| 2A | Movies CRUD with layers (in memory) | ✅ |
| 2B | Request validation ✅, Shows API ✅, business rules (409s) ✅ | ✅ |
| 3 | PostgreSQL + JPA + Flyway: Movies (3A) ✅, Shows with a foreign key (3B) ✅, `@Transactional` (3C) ✅ | ✅ |
| 4 | Full domain: Theatre + Screen (4A) ✅, Seats (4B) ✅, prices per seat type (4C) ✅, time zones (4D) ✅, Bookings (4E) ✅; streams | ✅ |
| 5 | Seat booking: transactions, concurrency, locking | |
| 6 | Users + login: Spring Security + JWT | |
| 7 | Mock payment + booking lifecycle | |
| 8 | Pagination, Redis cache, tests, OpenAPI, Docker | |
| 9 | AI booking assistant (Spring AI, tool calls) + an MCP server exposing BMS tools (search shows, seat map, book) to any AI client like Claude | |

**Why this order:** each stage needs the one before it. You can't lock seats (5) before seats exist (4), and seats need a real database (3). Concepts are learned when the project needs them, not as theory up front.

---

## 1. Setup: JDK, Spring Initializr, Maven

**What we did**

- Installed JDK **Temurin 25** (LTS) and set `JAVA_HOME` in `~/.zshrc`.
- Generated the project with VS Code's Spring Initializr: Maven, Java 25, Jar packaging, package `com.lakshya.bms`, one dependency: **Spring Web MVC**.

**Why**

- **LTS JDK:** gets long-term security fixes; companies run LTS versions.
- **Spring Boot:** plain Spring needs lots of manual config. Boot gives sensible defaults ("auto-configuration") and an embedded Tomcat server, so the app runs with `java -jar` and needs no separately installed server.
- **Maven:** downloads libraries (dependencies) and builds the app. *Alternative:* Gradle, which is faster and more flexible, but Maven is simpler to read and more common in enterprise Java.
- **Jar packaging:** one self-contained file with the server inside. Easy to run anywhere and to put in Docker (Stage 8). *War* is the old style for deploying into an external Tomcat.

**Files** ([pom.xml](../pom.xml))

- `<parent>spring-boot-starter-parent 4.1.2</parent>`: the parent fixes the versions of hundreds of libraries so they work together. That's why our dependencies have no `<version>`.
- `spring-boot-starter-webmvc`: a **starter** is a bundle. This one pulls in Spring MVC, embedded Tomcat and Jackson (JSON). In Boot 4 it's called `webmvc`; in Boot 3 it was `spring-boot-starter-web`.
- `spring-boot-starter-webmvc-test`: JUnit, Mockito, MockMvc, used in tests only (`<scope>test</scope>`).
- `mvnw` (**Maven wrapper**): downloads the exact Maven version this project needs. Anyone can build with `./mvnw` without installing Maven, and everyone gets the same version.

**[Topic: JDK vs JRE vs JVM]** **[Topic: Maven lifecycle: compile, test, package]** **[Topic: dependency management and transitive dependencies]**

---

## 2. Stage 1: the app starts, and `GET /health`

### 2.1 The entry point: [BmsApplication.java](../src/main/java/com/lakshya/bms/BmsApplication.java)

```java
@SpringBootApplication
public class BmsApplication {
    public static void main(String[] args) {
        SpringApplication.run(BmsApplication.class, args);
    }
}
```

`@SpringBootApplication` is three annotations in one:

1. `@ComponentScan`: scan this package (`com.lakshya.bms`) **and everything under it** for classes marked `@Component`, `@Service`, `@Repository` or `@RestController`, and create them. A class outside this package is never found. That's the "package rule".
2. `@EnableAutoConfiguration`: "Tomcat is on the classpath? Start it. Jackson is there? Use it for JSON." Each auto-config only applies if you haven't defined your own (`@ConditionalOnMissingBean`).
3. `@Configuration`: this class may define beans.

`SpringApplication.run(...)` creates the **ApplicationContext**, Spring's container that holds all the objects ("beans"). It then starts Tomcat on port 8080.

### 2.2 Beans and dependency injection (the core idea of Spring)

- A **bean** is an object Spring creates and manages. By default there is **one instance per class** (a singleton), shared by every request.
- **Dependency injection (DI):** a class says what it needs in its constructor, and Spring passes it in. You never write `new MovieService(...)` yourself.
- **Why:** the classes aren't tied to each other. In Stage 3 we swap `InMemoryMovieRepository` for a database repository, and `MovieService` doesn't change at all, because it only knows the `MovieRepository` interface. In tests you pass in a fake.
- **Consequence to remember:** beans are singletons, so **never keep per-request data in a field** of a controller or service. Two users' requests would overwrite each other.

**[Topic: IoC / dependency injection]** **[Topic: bean scopes: singleton vs prototype vs request]** **[Topic: constructor vs field injection]**

### 2.3 The first endpoint: [HealthController.java](../src/main/java/com/lakshya/bms/controller/HealthController.java)

```java
@RestController
public class HealthController {
    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP", "service", "bms");
    }
}
```

**How a request reaches it**

1. `curl localhost:8080/health` opens a TCP connection to **Tomcat**.
2. Tomcat takes a thread from its pool (up to 200 by default) and hands the request to Spring's **DispatcherServlet**, the single entry point for every request.
3. At startup, DispatcherServlet built a routing table from every `@GetMapping`, `@PostMapping`, etc. It looks up `GET /health` → `HealthController.health()`.
4. The method returns a `Map`. Because the class is a `@RestController`, the return value is written as the response body. **Jackson** converts it to JSON: `{"status":"UP","service":"bms"}`.
5. No status was set, so the response is `200 OK`.

**Why a health endpoint:** load balancers and Kubernetes call it to check the app is alive before sending traffic to it.
*Tradeoff:* later we can replace it with **Spring Boot Actuator** (`/actuator/health`), which also checks the database and disk. Ours is hand-written to learn how routing works.

**[Topic: HTTP request/response anatomy]** **[Topic: servlet container / Tomcat thread pool]** **[Topic: DispatcherServlet and HandlerMapping]** **[Topic: JSON serialization with Jackson]**

---

## 3. Stage 2A: Movies CRUD with layers

### 3.1 The shape: three layers

```
curl → Tomcat → DispatcherServlet → MovieController → MovieService → MovieRepository → ConcurrentHashMap
          (HTTP in/out)               (HTTP only)       (business rules)  (storage only)
```

| Layer | Job | Must NOT do |
|---|---|---|
| Controller | read URL/body, pick status code | business rules, storage |
| Service | rules ("movie must exist before update") | know about HTTP |
| Repository | save / find / delete | business rules |

**Why layers:** each can change without touching the others. In Stage 3 only the repository changes, and in Stage 9 the AI agent calls the **same service** as the controller, so it gets the same rules.
*Tradeoff:* more files and some boilerplate for a small app. It pays off as soon as the app grows.

**Folder layout** follows the layers: `controller/`, `service/`, `repository/`, `entity/`, `dto/`, `exception/`.
*Alternative:* group by feature (`movie/`, `show/`, `booking/`), which scales better in big apps. Grouping by layer is easier to learn with.

**[Topic: layered architecture]** **[Topic: separation of concerns]**

### 3.2 The entity: [Movie.java](../src/main/java/com/lakshya/bms/entity/Movie.java)

- A plain class with `id, title, language, durationMinutes, genre`, plus getters and setters.
- The constructor has **no id**. The storage layer assigns the id (like a database's auto-increment), so a client can never pick or clash ids.
- **Watch out:** the constructor is `(String title, String language, int duration, String genre)`. `language` and `genre` are both `String`, so swapping them compiles fine and quietly stores wrong data.
- *Why a class and not a record:* it changes over time (`setTitle` in update), and in Stage 3 JPA needs a no-argument constructor and setters. Records can't do either.

### 3.3 DTOs: [MovieRequest](../src/main/java/com/lakshya/bms/dto/MovieRequest.java), [MovieResponse](../src/main/java/com/lakshya/bms/dto/MovieResponse.java), [ErrorResponse](../src/main/java/com/lakshya/bms/dto/ErrorResponse.java)

```java
public record MovieRequest(String title, String language, int durationMinutes, String genre) {}

public record MovieResponse(Long id, String title, String language, int durationMinutes, String genre) {
    public static MovieResponse from(Movie movie) { ... }
}
```

- A **DTO** (Data Transfer Object) is the shape the API promises to clients. The **entity** is how data is stored. They're kept separate.
- **Why:** later the entity gets fields clients must never see (internal flags, links to bookings). The API stays stable while storage changes. `MovieRequest` has **no id**, so the client can't set it.
- **Records:** immutable, with constructor, getters (`title()`), `equals`, `hashCode` and `toString` generated in one line. Ideal for data that only moves around.
- `MovieResponse.from(movie)` is a **static factory method**: the conversion code lives in one place.
- *Tradeoff:* one more class per resource plus mapping code. Big projects use MapStruct to generate the mapping.

**[Topic: Java records]** **[Topic: DTO vs entity]** **[Topic: immutability]**

### 3.4 The repository: [MovieRepository](../src/main/java/com/lakshya/bms/repository/MovieRepository.java) + `InMemoryMovieRepository`

*(`InMemoryMovieRepository` was deleted in Stage 3A; see 11.4.)*

```java
public interface MovieRepository {
    Movie save(Movie movie);
    Optional<Movie> findById(Long id);
    List<Movie> findAll();
    boolean existsById(Long id);
    void deleteById(Long id);
}
```

- **Interface first:** the service depends on this interface, not on the HashMap version.
- **The names copy Spring Data JPA** (`save`, `findById`, `existsById`, `deleteById`). In Stage 3, Spring Data **generates** this class from the interface, so the swap is almost free.
- `findById` returns `Optional<Movie>`, a box that's either full or empty, instead of `null`. The caller *has to* decide what "not found" means, so you can't forget and crash with a NullPointerException.

```java
private final Map<Long, Movie> store = new ConcurrentHashMap<>();
private final AtomicLong nextId = new AtomicLong(1);
```

**Why** `ConcurrentHashMap` **and** `AtomicLong` **instead of** `HashMap` **and** `long`**?**

- This repository is a **singleton**, and Tomcat runs requests on **many threads at once**, so two POSTs can run this code at the same moment.
- `nextId++` on a plain `long` is three steps: read, add 1, write. Two threads can both read `1`, and both movies get **id 1**, so one overwrites the other. That's a **race condition**.
- `AtomicLong.getAndIncrement()` does read+add+write as **one indivisible step** (a CPU compare-and-swap instruction), so every caller gets a unique id.
- A plain `HashMap` can corrupt itself when written by two threads. `ConcurrentHashMap` is built for this.
- *Tradeoff:* a tiny cost for safety. Everything is also lost on restart, which is why Stage 3 exists.

**[Topic: Optional]** **[Topic: race conditions, thread safety]** **[Topic: atomic operations / CAS]** **[Topic: ConcurrentHashMap vs HashMap vs synchronized]**

### 3.5 The service: [MovieService.java](../src/main/java/com/lakshya/bms/service/MovieService.java)

```java
private Movie findOrThrow(Long id) {
    return movieRepository.findById(id)
            .orElseThrow(() -> new MovieNotFoundException(id));
}
```

- `findOrThrow`**:** opens the Optional box. If it's empty, it throws. The `() -> ...` is a **lambda**, a small function that runs only when needed. Used by `findById`, `update` and the 404 path.
- **Why throw instead of returning null:** the exception travels up to `GlobalExceptionHandler`, which turns it into a 404 **in one place**. The controller stays free of `if (movie == null)` checks.
*Tradeoff:* exceptions cost a bit (stack trace), which doesn't matter at this scale.
- **The service returns DTOs, not entities:** the entity never leaks past the service.
- `update` **= PUT = full replacement:** every field is overwritten, and a field you don't send becomes null.
*Alternative:* PATCH changes only the fields sent. More flexible, but you must tell "not sent" apart from "set to null".
- `update` **calls** `save()` even though the in-memory object was already changed (the map holds the same object). A database needs the save, so this keeps the code correct for Stage 3.
- `delete` **checks** `existsById` **first** → 404 if missing.
*Tradeoff:* returning 204 even when missing makes retries safe. We chose clarity.
**Hidden issue:** "check, then delete" is two steps, and another request could slip in between. This **check-then-act** gap is the same bug that causes double seat bookings in Stage 5.

**[Topic: lambdas and functional interfaces]** **[Topic: check-then-act race]** **[Topic: PUT vs PATCH]**

### 3.6 Errors: [MovieNotFoundException](../src/main/java/com/lakshya/bms/exception/MovieNotFoundException.java) + [GlobalExceptionHandler](../src/main/java/com/lakshya/bms/exception/GlobalExceptionHandler.java)

```java
@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(MovieNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleMovieNotFound(MovieNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(404, ex.getMessage()));
    }
}
```

- `MovieNotFoundException extends RuntimeException`: **unchecked**, so methods don't need `throws` everywhere. That's Spring's convention.
- `@RestControllerAdvice`: one class that catches exceptions from **all** controllers and turns them into proper JSON responses. Every 404 looks the same.
- *Without it:* the client would get Spring's default error body, or a 500 error.

**[Topic: checked vs unchecked exceptions]** **[Topic: @ControllerAdvice]**

### 3.7 The controller: [MovieController.java](../src/main/java/com/lakshya/bms/controller/MovieController.java)

| Endpoint | Method | Success | Why this status |
|---|---|---|---|
| `/movies` | POST | **201 Created** + `Location: /movies/{id}` | HTTP's rule: something new was made, and here's where it lives |
| `/movies` | GET | 200 + list | default |
| `/movies/{id}` | GET | 200 / **404** | 404 via the exception handler |
| `/movies/{id}` | PUT | 200 / 404 | returns the updated movie |
| `/movies/{id}` | DELETE | **204 No Content** / 404 | done, nothing to send back |

- `@RequestMapping("/movies")` on the class means the prefix is written once.
- `@PathVariable Long id` reads `{id}` from the URL. `@RequestBody` tells Spring to **parse the JSON body** with Jackson into a `MovieRequest`.
- `ResponseEntity` is used only where we set a status or header (POST, DELETE). Otherwise we return the object and Spring sends 200.
- **The controller has no business logic.** If it gets `if` statements about rules, they belong in the service.

**[Topic: REST resource design]** **[Topic: HTTP status codes 2xx/4xx/5xx]** **[Topic: idempotency (GET/PUT/DELETE vs POST)]** **[Topic: HTTP headers: Location, Content-Type]**

### 3.8 One request traced end to end: `GET /movies/99`

1. Tomcat thread → DispatcherServlet → route `GET /movies/{id}` → `MovieController.findById(99)`
2. → `MovieService.findById(99)` → `findOrThrow(99)` → `repository.findById(99)` → `Optional.empty()`
3. → `orElseThrow` runs the lambda → throws `MovieNotFoundException("Movie not found with id 99")`
4. The exception passes up through the service and controller (nobody catches it) → DispatcherServlet asks the exception handlers → `GlobalExceptionHandler.handleMovieNotFound`
5. → `404` + `{"status":404,"message":"Movie not found with id 99"}`

---

## 4. Verified results (run on 21 Dec 2026)

| Request | Result |
|---|---|
| POST Dune | `201`, `Location: /movies/1`, body with id 1 |
| GET /movies | `200`, list with 1 movie |
| GET /movies/99 | `404`, `{"status":404,"message":"Movie not found with id 99"}` |
| PUT /movies/1 | `200`, title "Dune: Part Two" |
| DELETE /movies/1 | `204` |
| DELETE /movies/1 again | `404` |

---

## 5. Quiz answers (Stage 2A)

**Q1. Restart the app, then** `GET /movies/1`**?** → **404.** ✅ Your answer was right. Memory is wiped on restart, and the id counter also restarts at 1. Real data must outlive the process, which is why Stage 3 adds PostgreSQL.

**Q2. POST only** `{"title":"Dune"}`**?** → **400 Bad Request** (tested). Not 204 (204 = "no content", the DELETE success code), and not 201 either.

- **Why:** Spring Boot 4 uses **Jackson 3**, which by default refuses to turn a *missing* value into a primitive `int` (`FAIL_ON_NULL_FOR_PRIMITIVES`). The log says: `Cannot map null into type int`.
- **Correction:** earlier (1 Dec) I said Jackson would silently set it to `0`. That was true for Jackson 2 (Boot 3), not for Boot 4.
- **What's still bad:** the 400 body is Spring's generic one, `{"error":"Bad Request"}`, with no hint *which* field is wrong. And a request with a duration but no `language` or `title` **is still accepted with 201** (Strings become null). Stage 2B fixes both: validation rules plus a clear error listing each bad field.

**Q3. Remove** `@RequestBody`**, POST the same JSON?** → **400** (tested).

- Without `@RequestBody`, Spring **ignores the JSON body**. It tries to fill `MovieRequest` from **URL query parameters / form fields** instead (called "model attribute" binding).
- There are none, so `durationMinutes` (an `int`) can't be filled → binding error → 400.
- Proof: `POST /movies?title=Dune&durationMinutes=166` with no body returned **201** with `language: null, genre: null`.
- Lesson: `@RequestBody` is what says "the input is the JSON body".

**Q4. Two POSTs at the same moment, can both get id 1?** → **No.** `nextId.getAndIncrement()` in `InMemoryMovieRepository` is atomic (see 3.4). With a plain `long nextId; nextId++` they could.

---

## 6. Side lessons from the way

- **Lost work, Nov–Dec:** `MovieController` and most of `MovieService` disappeared before 1 Dec, and nobody noticed until a review. **Fix: git.** Now every working step is a commit.
- **Personal git on an office laptop** (set up 20 Dec):
  - `~/.gitconfig` has only `includeIf "gitdir:~/Desktop/bms/"` → `~/.gitconfig-personal`. Personal name + GitHub **noreply** email apply only inside this folder. Work repos are untouched.
  - A separate SSH key `~/.ssh/id_ed25519_personal` plus a host alias `github-personal` with `IdentitiesOnly yes`. Pushes here can never use the work key, and the accounts never get linked.
  - Remote: `git@github-personal:drago1107/bms.git` (private repo).
  - **[Topic: git config levels: system/global/local/includeIf]** **[Topic: SSH public-key authentication]**

---

## 7. Topics to learn separately (checklist)

**Java**

- [ ] Records
- [ ] Optional
- [ ] Lambdas and functional interfaces (full lesson in Stage 4)
- [ ] Generics (`List<MovieResponse>`, `ResponseEntity<Void>`)
- [ ] Checked vs unchecked exceptions
- [ ] Threads, race conditions, `AtomicLong` / CAS, `ConcurrentHashMap`

**Spring**

- [ ] IoC and dependency injection
- [ ] Beans and bean scopes
- [ ] Component scanning
- [ ] Auto-configuration
- [ ] DispatcherServlet and request mapping
- [ ] HttpMessageConverters / Jackson
- [ ] `@RestControllerAdvice`
- [ ] Spring Boot 3 → 4 changes (Jackson 3, starter names)

**HTTP / REST**

- [ ] Methods
- [ ] Status codes
- [ ] Idempotency
- [ ] PUT vs PATCH
- [ ] Headers (`Location`, `Content-Type`)
- [ ] REST resource naming

**Design**

- [ ] Layered architecture
- [ ] DTO vs entity
- [ ] Coding to interfaces

**Tools**

- [ ] Maven lifecycle and wrapper
- [ ] Git basics (commit, push, remote)
- [ ] SSH keys

---

## 8. Stage 2B part 1: request validation (done 24 Dec 2026)

**Problem:** the API accepted bad data. `{"title":"   ","durationMinutes":-5}` got `201`, and `{"title":"Dune"}` got a vague `400 "Bad Request"` that didn't say which field was wrong.

### 8.1 Where should validation happen?

| Where | Catches | Weakness |
|---|---|---|
| **API edge (request DTO)** ← this step | missing or blank fields, ranges, before any code runs | only checks the shape of one request |
| **Service** | business rules ("show time in the future", "no overlapping shows on a screen") | runs after the request was accepted |
| **Database** (NOT NULL, UNIQUE, CHECK) | the last safety net, even for buggy code or manual SQL | ugly errors, found late |

Real systems use **all three**: edge now, service rules with Shows, database constraints in Stage 3.

**Big benefit of checking at the edge:** a bad request is rejected **before** the service runs, so nothing is half-changed. A failed `PUT /movies/1` left Dune untouched: all or nothing.

### 8.2 How `@Valid` works

1. Jackson turns the JSON into a `MovieRequest`.
2. `@Valid` on the parameter makes Spring run the **validator** on every annotation in the record.
3. Any failure → `MethodArgumentNotValidException`, and **the controller method never runs**.
4. `GlobalExceptionHandler` turns it into a 400 that lists each bad field.

- **Jakarta Bean Validation** = the spec (the annotations).
- **Hibernate Validator** = the implementation that runs them (brought in by `spring-boot-starter-validation`).
- Validation is a separate starter: Boot took it out of the web starter (2.3) to keep apps that don't need it smaller.

### 8.3 The code

**[MovieRequest](../src/main/java/com/lakshya/bms/dto/MovieRequest.java)**: the rules live on the request DTO.

```java
@NotBlank(message = "title is required")
@Size(max = 200, message = "title must be at most 200 characters")
String title,
...
@NotNull(message = "durationMinutes is required")
@Positive(message = "durationMinutes must be greater than 0")
@Max(value = 600, message = "durationMinutes must be at most 600")
Integer durationMinutes,
```

- `@NotNull` rejects only `null`. `@NotEmpty` also rejects `""`. **`@NotBlank`** also rejects `"   "`: use it for text.
- **`int` → `Integer`:** an `int` can't be null, so "missing" couldn't be reported clearly (Jackson 3 just failed). An `Integer` can be null, so `@NotNull` gives a clear message. `Movie.java` didn't change: Java converts `Integer` to `int` automatically (**unboxing**).
- `@Size`/`@Max` limits stop absurd input (a 1 MB title). The database column will get the same limit in Stage 3.

**[MovieController](../src/main/java/com/lakshya/bms/controller/MovieController.java)**: `@Valid @RequestBody` on `create` and `update`. **The annotations do nothing without `@Valid`.**

**[ErrorResponse](../src/main/java/com/lakshya/bms/dto/ErrorResponse.java)**: one error format for all errors, `(status, message, errors)`, where `errors` is `Map<String, List<String>>` (every message for every bad field; see 8.7). A second constructor `(status, message)` keeps the 404 code unchanged.
- *Tradeoff:* a 404 now shows `"errors":{}`. You could hide empty fields with `@JsonInclude`.
- *Industry alternative:* Spring's built-in **`ProblemDetail`** (the RFC 9457 standard). Our own version is for learning; we may switch in Stage 8.

**[GlobalExceptionHandler](../src/main/java/com/lakshya/bms/exception/GlobalExceptionHandler.java)**: two new handlers.

| Exception | When | Response |
|---|---|---|
| `MethodArgumentNotValidException` | JSON is fine but breaks a rule | 400 + every bad field |
| `HttpMessageNotReadableException` | broken JSON, no body, `"abc"` for a number. Jackson fails **before** validation | 400 + a plain message |

- **Plain message for unreadable JSON:** Jackson's real error text shows Java class names. Don't leak internals to clients; log them on the server instead.
- **First version used `putIfAbsent`** (one message per field). Changed to **all messages per field, sorted** after the Q4 test. See 8.7.
- **400 vs 422:** some APIs use `422 Unprocessable Content` for "valid JSON, broken rules". Spring and most APIs use 400. Be consistent.

### 8.4 Verified results (24 Dec 2026)

| Request | Result |
|---|---|
| Valid POST | `201` |
| `{"title":"Dune"}` | `400`, 3 errors: language, genre, durationMinutes |
| Blank title + `-5` | `400`: `title is required`, `must be greater than 0` |
| `"durationMinutes":"abc"` | `400` "Request body is missing or is not valid JSON" |
| PUT with `""` title and `700` | `400`: `title is required`, `at most 600`. Movie 1 unchanged |

### 8.5 Things noticed while testing

- **The error order changes between runs.** The same request gave `language, genre, ...` then `durationMinutes, language, ...`. Hibernate Validator collects failures in a `HashSet`, which has no order, so `LinkedHashMap` can't fix it. Clients must look errors up by **name**, not position. For a stable order use a `TreeMap` (sorted). **Fixed in 8.7:** fields and messages are now sorted A–Z. **[Topic: HashMap vs LinkedHashMap vs TreeMap]**
- **`Connection: close` on 400s.** HTTP/1.1 normally keeps a connection open for the next request (**keep-alive**). Tomcat closes it after some errors, because after a bad request it can't be sure where the next request starts. **[Topic: HTTP keep-alive]**
- **`curl: (7) Couldn't connect`** = nothing listening on the port (the app was stopped or restarting). The request never reached Spring.
  - Connection refused = no server.
  - Timeout = a server exists but isn't answering (firewall, overload).
  - `5xx` = your code crashed.
  **[Topic: connection refused vs timeout vs 5xx]**
- zsh prints `%` at the end when a response has no final new line. It's not part of the response.

### 8.6 Quiz answers (Stage 2B validation)

**Q1. `PUT /movies/99` (missing) with `{}`: 400 or 404?** → **400** ✅ (tested).
- Validation runs while Spring prepares the method's arguments, **before** the method is called. The service never gets to look for movie 99.
- *Debate:* some say 404 should win ("the resource doesn't exist"). In practice "your request is malformed" is checked first, and that's Spring's order.

**Q2. POST with extra `"id":50` and `"rating":9`?** → **201**. The id comes from the counter (next number), not 50, and **no error** (tested in a scratch copy: got id 2).
- `MovieRequest` has no `id` or `rating` field, and Spring Boot configures Jackson to **ignore unknown fields**, so they're dropped silently.
- **The DTO protects the id:** the client can't set it because the request type has no place for it. Accepting fields you didn't mean to (like `id`, `role`, `price`) is a real security bug called **mass assignment**. **[Topic: mass assignment / over-posting]**
- *Tradeoff:* lenient means old servers keep working when new clients send extra fields. Strict (`FAIL_ON_UNKNOWN_PROPERTIES=true`) catches typos like `"titel"`.

**Q3. Remove `@Valid` from `update` only, PUT with `"title":""`?** → **200**, and the movie is saved with an **empty title**.
- The annotations on the record are just labels; without `@Valid` nothing reads them.
- It's 200 and not 201 because PUT updates an existing movie; 201 is only for creating.
- Lesson: every endpoint that takes a body needs `@Valid`. A test per endpoint catches a missing one (Stage 8).

**Q4. Title of 250 spaces?** → **two** rules fail (`@NotBlank`: all spaces; `@Size(max=200)`: 250 characters, and spaces count), but the client sees **one** message.
- Tested 3 times on the running app: `title is required`, then `title must be at most 200 characters`, then `title is required` again.
- `putIfAbsent` kept whichever failure came first, and the order isn't fixed (see 8.5). That led to the change in 8.7: now both messages are shown.
- Your answer "one rule fails" was half right: one message, but two rules.

### 8.7 Follow-up: show every error, not just one (commit `a1f4b95`)

**Your question:** "Shouldn't we show both errors?" **Yes.** One message per field had two problems:
1. **It hides information.** You fix the blank title, resubmit, and only then hear about the 200-character limit: two round trips instead of one.
2. **It's random.** The same request gave different answers, which makes the API hard to trust and to test.

| Option | Shape | Good | Bad |
|---|---|---|---|
| A. one message per field (old) | `"title": "..."` | simplest | hides errors, random |
| **B. all messages per field** ✅ chosen | `"title": ["...", "..."]` | shows everything, still looked up by field name | a bit more for clients to read |
| C. list of error objects | `[{"field":"title","code":"NotBlank","message":"..."}]` | most flexible (codes, rejected value) | clients must group by field |
| D. only the most important rule | `@GroupSequence` | no noisy messages | complex setup |

*Counterpoint:* for an all-spaces title, "at most 200 characters" is a bit misleading (the real problem is blank). Option D solves that, but most APIs accept the small noise.

```java
Map<String, List<String>> errors = new TreeMap<>();   // fields sorted A-Z
for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
    errors.computeIfAbsent(fe.getField(), field -> new ArrayList<>())
          .add(fe.getDefaultMessage());
}
errors.values().forEach(messages -> messages.sort(null));   // messages sorted A-Z
```

- `computeIfAbsent`: "give me this field's list, and create an empty one first if there isn't one". It replaces an `if (!containsKey) put(...)` block.
- `TreeMap` + `sort(null)` (`null` = natural order, A–Z for text) mean the **same request always gives the same response**.
- Result: 250 spaces → `{"title":["title is required","title must be at most 200 characters"]}`, identical on every run.

**Breaking change lesson**
- `errors.title` changed from a **string** to a **list**. A client doing `errors.title.toUpperCase()` would crash without changing anything itself. That's a **breaking change**.
- **Not wrong in itself, but wrong to ship silently to live clients.** You don't control when clients update: old mobile app versions, partner systems, other teams.
- **Safe changes:** add an endpoint; add an optional response field; add an optional request field.
- **Breaking changes:** remove or rename a field or endpoint; change a type; make an optional field required; change a status code or what a field means.
- **How real APIs do it:**
  1. Add alongside, e.g. a new `fieldErrors` next to the old `errors`.
  2. Deprecate the old one and give clients months.
  3. Version it: `/v1` and `/v2`, a header, or Stripe-style dated versions.
  4. Remove it once traffic logs show nobody uses it.
- **For BMS it was correct to change it directly:** no clients, nothing released. The lesson is to **settle formats like errors early**.
- Clients that ignore unknown fields (the **tolerant reader**) survive additions. That's why Spring ignores unknown fields (Q2).

**Restart lesson:** a curl right after saving still returned the old format. Saving a `.java` file doesn't change the running app: the JVM loaded the old compiled classes at startup. **Restart**, or add **Spring Boot DevTools** for automatic restarts.
- *DevTools tradeoff:* faster feedback, but one more dependency, and surprise restarts while you're testing.

**New topics:**
- [ ] Bean Validation annotations
- [ ] Boxing / unboxing
- [ ] Mass assignment
- [ ] HTTP keep-alive
- [ ] Map ordering
- [ ] `ProblemDetail` (RFC 9457)
- [ ] API versioning and breaking changes
- [ ] Backward compatibility / tolerant reader
- [ ] JVM class loading / Spring Boot DevTools

---

## 9. Stage 2B part 2, step A: Shows API (done 24 Dec 2026, commit `8e23438`)

**Problem:** a movie needs shows ("Dune at PVR Orion Mall, 10 Jan, 9:30 pm, ₹350"). This is the first **relationship**: a Show belongs to a Movie.

### 9.1 Decisions and tradeoffs

**URL shape: hybrid**

| Option | Example | Good | Bad |
|---|---|---|---|
| Nested only | `/movies/1/shows/5` | parent is visible | the show id is already unique, so `/movies/1` is redundant |
| Flat only | `/shows?movieId=1` | flexible filters later | "belongs to a movie" isn't visible |
| **Hybrid** ✅ | create/list `/movies/1/shows`, one show `/shows/5` | each URL does what it's best at | two styles |

- `movieId` comes **from the path, not the body**. If it were in both, they could disagree. One source of truth.
- Search like `/shows?city=...&date=...` comes in Stage 4.

**Show points to Movie by id (`Long movieId`), not by holding a `Movie` object.**
- Same as a database foreign key (`movie_id` column). Becomes `@ManyToOne` in Stage 3.
- *Tradeoff:* we look up the movie when we need it, but there's never a stale copy inside the show.

**Time: `LocalDateTime` (no time zone), all times IST for now.**

| Type | Means |
|---|---|
| `LocalDateTime` ✅ | date + time, no zone: "9:30 pm at the theatre" |
| `Instant` | an exact moment in UTC |
| `OffsetDateTime` | local time + offset (`+05:30`) |

- *Risk:* `@Future` compares with "now" in the **server's** zone. Cloud servers usually run in UTC (5.5 h behind IST).
- An offset like `2027-01-10T21:30:00+05:30` is **rejected** (400): `LocalDateTime` can't hold one.
- Fix later (Stage 4): each Theatre gets a time zone. **[Topic: java.time]** **[Topic: store time in UTC]**

**Money: `BigDecimal`, never `double`.**
- `0.1 + 0.2 = 0.30000000000000004` with `double`, because binary can't store most decimal fractions exactly.
- `@Digits(integer = 5, fraction = 2)` → at most ₹99,999.99.
- *Alternative:* store paise as `long` (`35000` = ₹350), as Stripe does. **[Topic: floating point vs BigDecimal]**

**`endTime` is calculated, not stored:** `startTime + movie duration`, worked out on every read.
- If a movie's length is corrected, every show's end time is right automatically.
- *Tradeoff:* a lookup on every read. Store derived values only when calculating is expensive, or when you need to **query** by them (see 10.3). **[Topic: derived data / denormalization]**

**`ShowService` reads `MovieRepository` directly** (not `MovieService`). Services calling services create tangled chains and return DTOs, not entities.

**One 404 handler for all resources:** abstract parent `NotFoundException`; `MovieNotFoundException` and `ShowNotFoundException` extend it; the handler catches the parent. New resources (Theatre, Seat, Booking) get 404s with no handler change. **[Topic: inheritance and polymorphism]**

### 9.2 The code

- [Show](../src/main/java/com/lakshya/bms/entity/Show.java): `id, movieId, theatre (String for now), startTime, price`
- [ShowRequest](../src/main/java/com/lakshya/bms/dto/ShowRequest.java): `@NotBlank` theatre, `@NotNull @Future` startTime, `@NotNull @DecimalMin("0.0", inclusive=false) @Digits(5,2)` price. No `movieId` (it comes from the URL).
- [ShowResponse](../src/main/java/com/lakshya/bms/dto/ShowResponse.java): `from(show, movie)` adds `endTime`.
- [ShowRepository](../src/main/java/com/lakshya/bms/repository/ShowRepository.java) + `InMemoryShowRepository` (deleted in Stage 3B, see 12.6): `findByMovieId` checks every show (an index fixes this in Stage 3).
- [ShowService](../src/main/java/com/lakshya/bms/service/ShowService.java): the movie must exist; list sorted by `startTime`.
- [ShowController](../src/main/java/com/lakshya/bms/controller/ShowController.java): no class-level `@RequestMapping` (two prefixes); `Location: /shows/{id}`.
- [NotFoundException](../src/main/java/com/lakshya/bms/exception/NotFoundException.java), [ShowNotFoundException](../src/main/java/com/lakshya/bms/exception/ShowNotFoundException.java)

```java
// list for a movie: 404 if the movie doesn't exist, sorted earliest first
Movie movie = findMovieOrThrow(movieId);
...
result.sort(Comparator.comparing(ShowResponse::startTime));
```
- **Missing movie → 404, not `[]`.** `[]` means "no shows"; 404 means "no such movie". Different answers.
- `ShowResponse::startTime` is a **method reference**, short for `r -> r.startTime()`. **[Topic: lambdas and method references]**

### 9.3 Verified results (24 Dec 2026)

| Request | Result |
|---|---|
| Show at 21:30 for Dune (166 min) | `201`, `Location: /shows/1`, `endTime` `2027-01-11T00:16:00` (next day, `java.time` handled it) |
| Earlier show created second | listed **first** (sorted) |
| `POST /movies/99/shows` | `404` "Movie not found with id 99" |
| Blank theatre, past time, `-5` price | `400` with 3 errors, sorted |
| `GET /shows/99` | `404` "Show not found with id 99" (new class, no handler change) |

### 9.4 Quiz answers (Shows step A)

**Q1. `"price": 350.999`?** → `400`, `@Digits(fraction = 2)` ✅

**Q2. Why `350.00` vs `299.5`?** → `BigDecimal` keeps the **scale** you sent ✅
- Trap: `new BigDecimal("350.00").equals(new BigDecimal("350"))` is **false** (scale is compared). Use `compareTo(...) == 0`.
- Led to the 2-decimal fix in 10.1.

**Q3. Delete movie 1, then `GET /shows/1`?** → `404` **"Movie not found with id 1"**. You asked for a show and were told a movie is missing.
- Cause: an **orphan** show whose parent was deleted.
- Your idea (delete children too = `ON DELETE CASCADE`) is one option; see 10.2 for why we blocked instead.

**Q4. `==` instead of `.equals` for `Long`?** → no error: a **silently wrong result**.
- `==` compares object addresses. `Long.valueOf` reuses cached objects for **−128 to 127**.
- Movie 1: same cached object → works. Movie 1000: two different objects → `false` → `[]` with `200`.
- Passes every test with small ids, breaks in production. **[Topic: Integer/Long cache, == vs equals]**

**Q5. Movie 99 + `price: -5`?** → `400` ✅. `@Valid` runs before the controller method, so the service never looks for the movie. Cheap checks first.

### 9.5 Side lessons
- Single objects came back `Transfer-Encoding: chunked`, a list once came with `Content-Length`. Both are fine ways to send a body.
- Count files in a commit (`11 files changed`) to catch files you forgot or didn't mean to add.

---

## 10. Stage 2B part 2, step B: business rules (done 27 Dec 2026, commit `9fb996c`)

### 10.1 Prices always stored with 2 decimals

```java
// in Show: constructor and setPrice both go through this
private static BigDecimal toMoney(BigDecimal amount) {
    return amount.setScale(2, RoundingMode.UNNECESSARY);
}
```
- `350` → `350.00`, `299.5` → `299.50`. One format, and `equals` stops failing on scale.
- **In the entity**, not the service: every Show is right, whoever creates it.
- `UNNECESSARY` = **never round**. Validation already blocks a 3rd decimal, so this only adds zeros. If one ever slipped through, it throws instead of quietly changing money to `351.00`. `HALF_UP` would round silently. **[Topic: RoundingMode, HALF_UP vs HALF_EVEN]**

### 10.2 409 Conflict: two new rules

| Code | Means | Example |
|---|---|---|
| 400 | the request is broken **by itself** | price `-5` |
| **409** | the request is fine but **clashes with existing data** | slot taken; movie still has shows |

Test: would this exact request succeed on an empty system? If yes, it's a 409. New [ConflictException](../src/main/java/com/lakshya/bms/exception/ConflictException.java) + handler.

**Rule 1: deleting a movie that has shows → blocked (409).**

| Option | Good | Bad |
|---|---|---|
| A. Cascade (delete shows too) | simple | once shows have **bookings**, wipes records of paid tickets |
| **B. Block** ✅ | nothing lost by accident; what a DB foreign key does by default (`ON DELETE RESTRICT`) | admin deletes shows first |
| C. Soft delete (`active = false`) | keeps history, undoable | every query must filter it |

Real systems: **C** for anything tied to money, **B** as a safety net, **A** only for disposable data (cart items, drafts). `MovieService` now also reads `ShowRepository`.

**Rule 2: no overlapping shows in one theatre (409).**
```java
// each show blocks the screen until its end + buffer;
// two blocks overlap when each one starts before the other one's block ends
if (start.isBefore(otherEnd.plusMinutes(CLEANING_BUFFER_MINUTES))
        && otherStart.isBefore(end.plusMinutes(CLEANING_BUFFER_MINUTES))) {
    throw new ConflictException(...);
}
```
- The core check `start < otherEnd && otherStart < end` covers every case: partly overlapping, one inside the other, or the same times.
- It runs **before** `save()`, so a rejected show doesn't use up an id. (In a real DB, sequences can still leave gaps; never assume ids are consecutive.)

### 10.3 Cleaning buffer between shows (20 min)

First version used strict `isBefore`, so back-to-back shows (one ends 21:30, next starts 21:30) were allowed. Not realistic: the screen must be emptied and cleaned.
- **Real numbers:** no industry standard; common practice is **15–25 min** turnaround (Indian cleaning crews get ~10–15 min). **20 min** chosen.
- It's a **constant** for now. Later it belongs on the Theatre/Screen (config), since big screens need longer.
- `endTime` shown to users stays the **movie's** end. The buffer is internal screen time, not something the audience sees.
- **Not modelled yet (real India):** 10–25 min of ads before the film (a 2025 consumer court case made PVR print the real film start time), and the **interval** in Indian films. Both make a show occupy the screen longer than the movie's runtime.
- **DB note:** to find clashes with one indexed query (`start_time < ? AND end_time > ?`), you'd **store** `end_time`. Postgres can even enforce no-overlap itself with an **exclusion constraint** (`EXCLUDE USING gist` on a time range), which also fixes the race in Q2 below. **[Topic: Postgres exclusion constraints / range types]**

### 10.4 Verified results (27 Dec 2026, on your app)

| Request | Result |
|---|---|
| Show with `"price":350` | `201`, `"price":350.00` |
| Jawan at 23:00 inside Dune's 21:30–00:16 | `409` "already has show 1 ..." |
| Jawan 18:41–21:30 (touching), **before** the buffer | `201` |
| Same, **with** the 20 min buffer | `409` |
| Jawan 18:21–21:10 (exactly 20 min gap) | `201` |
| Jawan 00:35 (19 min after) / 00:36 (20 min after) | `409` / `201` |
| `DELETE /movies/1` with a show | `409` "Cannot delete movie 1: it has 1 show(s). Delete them first." |

Noticed: no `Connection: close` on 409 (it's a normal answer from our code). The message prints `21:30`, not `21:30:00`: `LocalDateTime.toString()` drops zero seconds, so format times yourself when the exact format matters.

### 10.5 Quiz answers (step B)

**Q1. Lowercase `"pvr orion mall"` at the same time?** → `201`, **no clash** (tested). Strings are compared exactly.
- Your fixes: lowercase before comparing (a patch: `"PVR Orion"` vs `"PVR Orion Mall"` or extra spaces still break it), or use **ids** ✅ (the real fix, Stage 4 Theatre entity).
- Lesson: never use free text as an identity.

**Q2. Two clashing requests at the exact same moment?** → **both can get 201.**
- **Check-then-act race:** both threads run `findByTheatre`, both see no clash, both `save`. `ConcurrentHashMap` makes each single call safe, not the sequence of calls.
- Fixes: `synchronized` (works on **one** server only); a DB constraint (exclusion constraint) or row lock (`SELECT ... FOR UPDATE`) across servers. Stage 5 (seat booking has the same problem). **[Topic: race conditions, check-then-act]**

**Q3. `PUT /movies/1` with length 300 after shows exist?** → `200`. Nothing checks clashes on update.
- `endTime` is derived, so Dune's show now ends at 02:30 and **silently overlaps** Jawan at 00:16.
- You said "we're not allowing that": the right instinct, but the code didn't do it yet. **Fixed in 10.6.**

**Q4. Back-to-back shows realistic?** → No. Your 20 min matches real practice (10.3). ✅

**New topics:**
- [ ] HTTP 409 vs 400 vs 422
- [ ] Foreign keys: `ON DELETE CASCADE` / `RESTRICT`, soft delete
- [ ] Interval overlap check
- [ ] Check-then-act races, `synchronized`, DB locks
- [ ] Postgres exclusion constraints and range types
- [ ] `BigDecimal` scale, `RoundingMode`
- [ ] `Integer`/`Long` cache, `==` vs `equals`

### 10.6 Follow-up: changing a movie's length re-checks clashes (27 Dec 2026)

**Bug (Q3 above):** `PUT /movies/1` with a longer length succeeded, and because `endTime` is derived, Dune's show silently ran into the next show.

| Option | Good | Bad |
|---|---|---|
| A. Block any length change while shows exist | simplest | blocks harmless typo fixes (166 → 165) |
| **B. Re-check clashes only when the movie gets longer** ✅ | blocks only what really breaks | more code |
| C. Allow it, move or cancel the clashing shows | nothing blocked | moves shows people booked; never silently |

- A **shorter** movie ends earlier, so it can't create a clash. Skipping the check is correct and cheaper.
- **The clash rule moved into its own class, [ShowClashChecker](../src/main/java/com/lakshya/bms/service/ShowClashChecker.java)** (`@Component`), used by both `ShowService` and `MovieService`. Copying it would drift; a service calling a service tangles. One rule, one place (**single responsibility**).
- `findClash` returns `Optional<Clash>` and doesn't throw. It answers the question; each caller writes its own error message.
- `Clash` is a `private record` inside the class: a tiny data holder nobody else needs.
- **The movie's own other shows use the new length too.** A 100 min movie with shows at 10:00 and 12:00 (exactly 20 min gap): making it 101 min clashes with its own 12:00 show.
- **Check before changing anything.** `InMemoryMovieRepository.findById` returns the **same object** stored in the map, so a setter changes stored data immediately, before `save()`. With no transactions to undo, the check must come first. In Stage 3 JPA behaves the same (**dirty checking**), and `@Transactional` rolls back on an error. **[Topic: JPA dirty checking, @Transactional]**
- 6 parameters on `findClash` is a smell; bundle them into a record if it grows. **[Topic: parameter object]**

**Verified on your app (27 Dec 2026):**

| Request | Result |
|---|---|
| Dune 21:30–00:16, Jawan 00:36 (20 min gap) | both `201` |
| `PUT` Dune to 170 min (would end 00:20) | `409` "Cannot change length of movie 1 to 170 min: its show 1 at PVR Orion Mall would clash with show 2 ..." |
| `GET /movies/1` after the 409 | still `166`: nothing changed |
| `PUT` Dune to 160 min (shorter) | `200`, no check |
| Scratch copy: own-show clash (100 → 101 min) | `409` naming its own other show |

**Quiz answers (10.6), all 4 right:**
- **Q1. `endTime` after the 160 change?** → `00:10` ✅. Derived from the movie's length on every read, so the show needed no update.
- **Q2. Jawan to 600 min with nothing after it?** → `200` ✅ (tested). A clash needs another show in the way.
- **Q3. Why `skipShowId`?** → otherwise a show is compared with **itself** ✅. Same start time, so the overlap test is always true: **every** length increase would get a 409, even with no other shows.
- **Q4. Two admins at once?** → **race condition** ✅ (check-then-act). Both checks read the data before either one writes, so both pass. Needs a DB constraint or lock (Stage 5).

---

## 11. Stage 3A: Movies on PostgreSQL (done 27 Dec 2026, commit `998a7d7`)

**Goal:** data must survive a restart. Movies move from a `Map` in memory to a real `movies` table. Shows stay in memory until 3B.

| Piece | Before (Stage 2) | After (3A) |
|---|---|---|
| Where data lives | a `ConcurrentHashMap`, lost on restart | the `movies` table in Postgres, **survives restarts** |
| Who creates the table | nobody | **Flyway**, from `V1__create_movies.sql` |
| Repository | `InMemoryMovieRepository`, written by hand | an **interface only**; Spring Data writes the class |
| Who picks the id | `AtomicLong` | Postgres (`GENERATED ALWAYS AS IDENTITY`) |
| Controllers and services | | **unchanged** (one line in `MovieService`). That's the payoff of coding to the repository interface since Stage 2A (3.4). |

### 11.1 Where the database runs: Docker

**The rule:** the org databases on this laptop must never be touched. That decides it.

| Option | How | Good | Bad |
|---|---|---|---|
| A. The installed PostgreSQL 14 (`/Library/PostgreSQL/14`) | add a `bms` database to that server | already installed | **shares a server** with anything else on it; needs the admin password and `sudo`; version 14 reached end of life in Nov 2026 |
| **B. Docker** ✅ | a separate Postgres in a container just for BMS | **fully separate**: own server, own data, own port; delete it any time; same setup reused for tests (Stage 8) | Docker Desktop must be running (~1–2 GB memory) |

**What a container is:** an isolated box running one program, here a Postgres server. It has its own files and its own port, and it can't see any other database on the machine or on the network.

**Step 1: the password stays out of shell history and out of git:**
```bash
read -s "BMS_DB_PASSWORD?Password for local bms DB: "; export BMS_DB_PASSWORD; echo
```
- `read -s` = type it without it showing. `export` = the app started from **this terminal tab** can read it. Another tab doesn't have it.

**Step 2: start the container (once):**
```bash
docker run -d --name bms-postgres -e POSTGRES_DB=bms -e POSTGRES_USER=bms -e POSTGRES_PASSWORD="$BMS_DB_PASSWORD" -p 127.0.0.1:5433:5432 -v bms-pgdata:/var/lib/postgresql/data postgres:17
```

| Part | What it does |
|---|---|
| `-d` | run in the background |
| `--name bms-postgres` | a name, so you can `docker start` / `docker stop` it later |
| `POSTGRES_DB/USER/PASSWORD` | on first start, creates an empty `bms` database and a `bms` user |
| `-p 127.0.0.1:5433:5432` | laptop port 5433 → container port 5432. **Only this laptop** can connect (see Q4 in 11.8). 5433, so it never clashes with PG 14 on 5432 |
| `-v bms-pgdata:...` | data lives in a **volume**, so it survives container restarts and even `docker rm` |
| `postgres:17` | a fixed major version, so it never changes under you |

**Step 3: check it's empty and separate:**
```bash
docker exec bms-postgres psql -U bms -d bms -c '\l'
```
Only `bms`, `postgres`, `template0`, `template1`: a server of its own. No tables yet; Flyway makes them.

**After a laptop reboot:** start Docker Desktop, then `docker start bms-postgres`. Port 5433 only answers while the container runs.

**DBeaver (to look at tables):**
- New connection → PostgreSQL → host `localhost`, port **5433**, database `bms`, user `bms`.
- Name it **`PERSONAL - BMS (local docker)`**, give it a different colour/type from org connections, put it in a Personal folder.
- **Tick "Read-only connection".** DBeaver is for looking. Every table change goes through a Flyway file (11.3), or other copies of the database never get it.

**[Topic: Docker containers, images, volumes, port mapping]**

### 11.2 JPA, Hibernate, Spring Data: four layers

Stage 2 stored Java objects in a `Map`. A database stores **rows**. Something has to turn objects into rows and back. That's an **ORM** (Object-Relational Mapper).

| Layer (lowest → highest) | What it is | What we write |
|---|---|---|
| **JDBC** | Java's basic database API | SQL text + code copying every column into fields by hand |
| **JPA** (Jakarta Persistence) | a **spec**: annotations (`@Entity`, `@Id`, `@ManyToOne`) that describe how a class maps to a table | annotations on `Movie` |
| **Hibernate** | the **implementation** of JPA: generates and runs the SQL | nothing, it runs underneath |
| **Spring Data JPA** | generates repository classes from interfaces | `interface MovieRepository extends JpaRepository<Movie, Long>` |

- Same pattern as validation (8.2): **Jakarta Validation** is the spec, **Hibernate Validator** the implementation.
- **HikariCP** comes with it: a **connection pool** that keeps ~10 database connections open. Opening a new connection per request takes milliseconds (TCP + login); borrowing one from the pool takes microseconds.
- **Tradeoff:** much less code, but the SQL is hidden. Classic traps (N+1, 12.5) come from not knowing what SQL ran. So we **log every SQL statement**.
- *Alternatives:* `JdbcTemplate` (write SQL yourself), jOOQ (type-safe SQL), MyBatis.

**[Topic: ORM, JPA vs Hibernate]** **[Topic: connection pooling, HikariCP]**

### 11.3 Migrations: tables come only from code (Flyway)

Your rule: *"tables should be created only from code, and checked from code."* That's exactly how real teams work.

| Option | How tables get made | Verdict |
|---|---|---|
| By hand in DBeaver / psql | someone types `CREATE TABLE` | ❌ no history, no review, nobody else gets it (**schema drift**) |
| Hibernate `ddl-auto=update` | Hibernate alters tables at startup to match the classes | ❌ demos only: can't rename or drop safely, no history, nobody reviews the SQL |
| **Flyway** ✅ | versioned SQL files in the repo: `V1__...sql`, `V2__...sql` | ✅ industry standard |

**How Flyway works at every startup:**
1. Reads its own table `flyway_schema_history`: which versions already ran.
2. Runs only the **new** files, in version order, and records each one.
3. Stores a **checksum** (fingerprint) of each file. If an applied file is edited, startup **fails** (Q1 in 11.8).

**Then Hibernate checks:** `spring.jpa.hibernate.ddl-auto=validate` makes Hibernate compare every entity with the real tables and columns at startup. Mismatch → the app refuses to start. That's the "checked from code" part.

*Alternative:* Liquibase (XML/YAML, built-in rollbacks; more features, more setup). **[Topic: database migrations, Flyway, schema drift]**

### 11.4 The code, file by file

**1. [pom.xml](../pom.xml)**: four new dependencies:

| Dependency | Why |
|---|---|
| `spring-boot-starter-data-jpa` | JPA + Hibernate + Spring Data + HikariCP |
| `spring-boot-starter-flyway` | in **Boot 4**, Flyway's auto-run lives in its own starter. `flyway-core` alone silently does nothing: a common Boot 4 gotcha |
| `flyway-database-postgresql` | Flyway's Postgres support (a separate module) |
| `postgresql` (`runtime`) | the JDBC driver. `runtime` = our code never imports it; only the connection uses it |

No version numbers: the Spring Boot parent picks versions that work together.

**2. [application.properties](../src/main/resources/application.properties)**
```properties
spring.datasource.url=jdbc:postgresql://localhost:5433/bms
spring.datasource.username=bms
spring.datasource.password=${BMS_DB_PASSWORD}
spring.jpa.hibernate.ddl-auto=validate
spring.jpa.open-in-view=false
logging.level.org.hibernate.SQL=DEBUG
```
- **`${BMS_DB_PASSWORD}`**: read from the environment, so the password is **never in git**. A private repo still leaks if it's ever shared, cloned or made public. Real apps get secrets the same way (Docker, Kubernetes, AWS Secrets Manager). **[Topic: 12-factor config, secrets management]**
- **`ddl-auto=validate`**: check only, never change tables (11.3).
- **`open-in-view=false`**: Boot's default (`true`) keeps a database session open until the HTTP response is written, which hides lazy-loading queries (12.5). Most teams switch it off.
- **SQL logging**: every statement Hibernate runs appears in the app log. Nothing hidden.

**3. [V1__create_movies.sql](../src/main/resources/db/migration/V1__create_movies.sql)**
```sql
CREATE TABLE movies (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    title            VARCHAR(200) NOT NULL,
    language         VARCHAR(50)  NOT NULL,
    duration_minutes INTEGER      NOT NULL CHECK (duration_minutes BETWEEN 1 AND 600),
    genre            VARCHAR(50)  NOT NULL
);
```
- **The file name is the contract:** `V` + version + **two** underscores + description. In `src/main/resources/db/migration/`, where Flyway looks by default.
- **`NOT NULL` and `CHECK` repeat the DTO rules on purpose.** Third layer of validation (8.1): the database is the last safety net, even against buggy code or SQL typed by hand.
- **`GENERATED ALWAYS AS IDENTITY`**: Postgres picks the id; nobody can insert their own, even by mistake. (Modern replacement for `SERIAL`.)

**4. [MovieRequest](../src/main/java/com/lakshya/bms/dto/MovieRequest.java)**: `@Size(max = 50)` on `language` and `genre`.
- The columns are `VARCHAR(50)`. Without it, a 60-character language passes validation and **crashes in the database with a 500**. Edge rules and database limits must agree.

**5. [Movie.java](../src/main/java/com/lakshya/bms/entity/Movie.java)**: now a JPA entity:
```java
@Entity
@Table(name = "movies")
public class Movie {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    ...
    protected Movie() {}   // for JPA
```
- `@Entity` = this class maps to a table. `@Table` = which one.
- `@GeneratedValue(IDENTITY)` = the database assigns the id on `INSERT`, and Hibernate reads it back.
- **Empty constructor:** when Hibernate reads a row, it first creates an empty `Movie`, then fills each field from the columns. It can't guess the order or meaning of your 4-argument constructor. `protected` = only JPA (and subclasses) should use it. Forgetting it fails only on reads (Q2 in 11.8).
- **No `setId`:** the database owns the id now.
- `durationMinutes` → column `duration_minutes` automatically (camelCase → snake_case).

**6. [MovieRepository](../src/main/java/com/lakshya/bms/repository/MovieRepository.java)**: one line:
```java
public interface MovieRepository extends JpaRepository<Movie, Long> {}
```
- `<Movie, Long>` = entity type, id type. At startup Spring Data creates a class with `save`, `findById`, `findAll`, `existsById`, `deleteById`, `count`, … The same names we copied in Stage 2A (3.4), so `MovieService` didn't change.

**7. `InMemoryMovieRepository` deleted.** If it stayed, Spring would find **two** `MovieRepository` beans and refuse to start (it can't choose which to inject).

**8. [MovieService](../src/main/java/com/lakshya/bms/service/MovieService.java)**: `findAll(Sort.by("id"))`.
- SQL `SELECT` without `ORDER BY` has **no guaranteed order**. It often looks sorted on a small table, until it doesn't (after updates, deletes, or parallel scans).

### 11.5 One request traced: `POST /movies` now

1. Controller → `@Valid` → `MovieService.create` → `new Movie(...)` (id is `null`)
2. → `movieRepository.save(movie)`: Spring Data sees `id == null` → new entity → Hibernate `persist`
3. → borrows a connection from **HikariCP** → `insert into movies (duration_minutes,genre,language,title) values (?,?,?,?)`
4. → Postgres assigns the id from its identity sequence and returns it → Hibernate sets `movie.id` → connection back to the pool
5. → `MovieResponse.from(movie)` → `201` with the id

The `?` marks are **bind parameters**: values are sent separately from the SQL text, so a title like `'); DROP TABLE movies;--` is just text. That's what prevents **SQL injection**. **[Topic: prepared statements, SQL injection]**

### 11.6 Verified results (27 Dec 2026, on your app)

| Check | Result |
|---|---|
| Startup log | `Migrating schema "public" to version "1 - create movies"`, `Successfully applied 1 migration` |
| `POST /movies` Dune | `201`, id 1, `insert into movies ...` in the log |
| **Restart the app** (verified: process started 18:37:17, after Dune was created) | `GET /movies` → Dune still there |
| `\dt` in the container | `movies` + `flyway_schema_history` (V1, success) |
| DBeaver | connected to `bms` on port 5433 |

### 11.7 What testing showed (scratch copy + throwaway database)

- **Hidden SQL:** one `DELETE /movies/2` ran **3 queries**: `select count(*)` (`existsById`), a `select` (Spring Data's `deleteById` loads the row first), then `delete`. Every `PUT` also does a `select` before the `update`. The ORM tradeoff, and why SQL logging is on.
- **Ids are never reused.** Deleted movie 2, restarted, the next movie got **id 3**. Sequences never go back (and also skip numbers on rollbacks). Never assume ids are consecutive.
- **Missing password** → startup fails: `password authentication failed for user "bms"`. Better than starting broken.
- **Entity and table disagree** (renamed `genre` → `category` in Java) → `Schema-validation: missing column [category]`. That's `ddl-auto=validate` doing its job.
- **`./mvnw test` now needs the database** too (`BmsApplicationTests` starts the full app). Stage 8 fixes this with Testcontainers.

### 11.8 Quiz answers (Stage 3A): 2 right, 2 new lessons

**Q1. Add a column to `V1` after it already ran, then restart?** → "it gives an error" ✅ (tested). The app **refuses to start**:
```
Migration checksum mismatch for migration version 1
-> Applied to database : -1123990084
-> Resolved locally    : 293634350
```
- **Why it's right, even though it feels strict:** V1 is marked done and never runs again. If editing were allowed, **your** database would never get the new column, but a **new** database (teammate, test DB, new server) would. Same app, different tables, nobody notices until production breaks. The checksum turns silent drift into a loud error.
- **Do instead:** add `V3__add_rating_to_movies.sql` with `ALTER TABLE movies ADD COLUMN rating NUMERIC(3,1);`. History only grows, like git commits or a bank statement.
- **How big companies handle it:**
  - Applied migrations are **never edited**; every change is a new file, reviewed in the PR like code.
  - **CI runs all migrations on a fresh database** for every PR.
  - **Exception:** a migration that only ran on your laptop and isn't merged yet: edit it, then reset your local DB or run `flyway repair`. Once on `main`, it's frozen.
  - **Expand and contract** for risky changes (rename `genre` → `category`): add `category` → write both → read `category` → drop `genre` weeks later. Old and new app versions keep working during the rollout.
  - **Huge tables:** some changes lock the table; on 100M rows that's an outage. Use safe forms like `CREATE INDEX CONCURRENTLY`.
  - After hundreds of migrations, teams squash them into one **baseline**.
- **[Topic: expand and contract, zero-downtime schema changes]**

**Q2. Forget `protected Movie() {}`: when does it fail?** → you said "idk". Tested; it's sneaky:

| When | What happened |
|---|---|
| Compile | ✅ fine: Java doesn't know JPA's rules |
| Startup | ✅ starts; only a quiet `INFO HHH000182: No default (no-argument) constructor for class Movie` |
| `POST /movies` | ✅ `201`: **you** call `new Movie(...)`; Hibernate only inserts |
| `GET /movies/1` | ❌ `500 InstantiationException: No default constructor for entity 'Movie'` |

- Reading a row is the moment **Hibernate** must create the object itself.
- **Lesson:** a bug that passes compile, startup and writes, and fails only on reads, is why tests must cover **save, then load** (Stage 8). And read startup logs.

**Q3. Same `GET /movies/1` twice: how many selects?** → 2 ✅. But why:
- Each request gets its **own** short JPA session, the **persistence context**. It caches objects it loaded (the **first-level cache**), but only for that one session.
- `findById(1)` twice **in one request** → 1 select. Across **two requests** → 2 sessions → 2 selects.
- Caching across requests is a deliberate choice with a hard problem (stale data). That's Redis, Stage 8. **[Topic: persistence context, first-level vs second-level cache]**

**Q4. Why `127.0.0.1:5433` and not just `5433`?** → you said "idk".
- `-p 5433:5432` alone listens on **every network interface**: Wi-Fi, office LAN, VPN. Anyone on the office network could reach `your-laptop-IP:5433` and start guessing the password.
- `127.0.0.1` is **loopback**, "this machine only". Nothing outside the laptop can reach it.
- Real world: bots scan constantly for open database ports. In 2017 attackers wiped tens of thousands of exposed MongoDB and Elasticsearch servers and left ransom notes. **Expose only what must be reachable.** **[Topic: network interfaces, loopback, least exposure]**

---

## 12. Stage 3B: Shows on PostgreSQL (done 28 Dec 2026, commit `da988ee`)

**Goal:** shows move to a `shows` table that **belongs to** `movies` through a foreign key. Now the database itself guarantees the rules we wrote by hand in 2B.

| Piece | Before (2B, in memory) | After (3B) |
|---|---|---|
| Link to the movie | `Long movieId` field: just a number | `@ManyToOne Movie movie` + a **foreign key** in Postgres |
| "No show without a movie" | Java check only | Java check **+** the database (FK) |
| "Can't delete a movie with shows" | Java check: loaded every show to count | `count(*)` query **+** the FK refuses |
| Sorting a movie's shows | Java `sort()` | SQL `ORDER BY start_time` |
| Show lookups | a full loop over the map | **indexes** |

### 12.1 The migration: [V2__create_shows.sql](../src/main/resources/db/migration/V2__create_shows.sql)

```sql
CREATE TABLE shows (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    movie_id   BIGINT       NOT NULL REFERENCES movies (id),
    theatre    VARCHAR(100) NOT NULL,
    start_time TIMESTAMP    NOT NULL,
    price      NUMERIC(7,2) NOT NULL CHECK (price > 0)
);
CREATE INDEX idx_shows_movie_id ON shows (movie_id);
CREATE INDEX idx_shows_theatre_start_time ON shows (theatre, start_time);
```
- **V2, a new file.** V1 is never touched (11.8 Q1). On your database Flyway ran only V2; Dune stayed.
- **`REFERENCES movies (id)`** = the **foreign key**:
  - you can't insert a show with `movie_id = 99` if movie 99 doesn't exist;
  - you can't delete a movie while shows point to it.
- **No `ON DELETE` clause** → default **`NO ACTION`**: refuse the delete (like `RESTRICT`; the check just runs at the end of the statement). That's option B from 10.2, now enforced by Postgres.
  - `ON DELETE CASCADE` would delete the shows too: dangerous once shows have bookings.
  - `ON DELETE SET NULL` makes no sense here (`movie_id` is `NOT NULL`).
- **`TIMESTAMP`** (no time zone) matches Java's `LocalDateTime`. Times are IST wall-clock times for now; time zones come with theatres in Stage 4.
- **`NUMERIC(7,2)`**: exact decimal, 7 digits total, 2 after the point (max 99999.99). The database twin of `@Digits(integer = 5, fraction = 2)` and `BigDecimal`. **Never `FLOAT`/`DOUBLE` for money**: `0.1 + 0.2 = 0.30000000000000004`.
- **`CHECK (price > 0)`**: same rule as `@Positive`, enforced even for SQL typed by hand.
- `\d shows` on your database showed all of it: `shows_pkey`, both indexes, `shows_price_check`, `shows_movie_id_fkey`.

### 12.2 Indexes: why, and when Postgres actually uses them

**What an index is:** a separate sorted structure (a **B-tree**) that maps a value → the rows that have it. Like the index at the back of a book: instead of reading every page for "Kafka", you look it up and jump to pages 112 and 340.

**Postgres does NOT create an index for a foreign key column** (MySQL does). It only auto-indexes primary keys and `UNIQUE` columns. Without `idx_shows_movie_id`, two things read the **whole** `shows` table:
1. "shows of movie 1" (list, count);
2. **deleting a movie**: Postgres must check that no show points to it, so it scans all shows for every movie delete.

**Tested on a throwaway database (28 Dec 2026):** `EXPLAIN ANALYZE SELECT * FROM shows WHERE movie_id = 1`

| Table size | Index? | Plan Postgres chose | Rows read | Time |
|---|---|---|---|---|
| 10,003 rows | no | **Seq Scan** (read every row) | 10,003 (9,982 thrown away) | 0.218 ms |
| 10,003 rows | yes | **Bitmap Index Scan** on `idx_shows_movie_id` | 21 | 0.022 ms (**10x faster**) |
| 3 rows | yes | **Seq Scan** (index ignored!) | 3 | 0.005 ms |

- At 10 million rows the gap is seconds vs milliseconds.
- **Why ignore the index at 3 rows?** The whole table fits in one 8 KB page. Reading the index **and then** the table is more work than just reading that one page. The **query planner** estimates the cost of each plan from table **statistics** and picks the cheapest. An index is an option, not an order.
- On your real database (2 rows, statistics not collected yet) the planner guessed the table might be big and picked the index. Statistics get refreshed by `ANALYZE` (autovacuum runs it). Same query, different plan: always check with `EXPLAIN` on real data sizes.
- **`(theatre, start_time)` is a composite index:** sorted by theatre, then by time inside each theatre. It serves `WHERE theatre = ?` and `WHERE theatre = ? AND start_time > ?`, but **not** `WHERE start_time > ?` alone (like a phone book sorted by surname, then first name: useless for "everyone named Rahul"). That's the **leftmost prefix** rule.
- **Cost of indexes:** every `INSERT`/`UPDATE`/`DELETE` also updates each index, and they use disk. Index what you **search or join by**, not every column.

**[Topic: B-tree indexes, composite indexes, leftmost prefix]** **[Topic: EXPLAIN / EXPLAIN ANALYZE, query planner]**

### 12.3 The entity: [Show.java](../src/main/java/com/lakshya/bms/entity/Show.java)

```java
@ManyToOne(fetch = FetchType.LAZY, optional = false)
@JoinColumn(name = "movie_id")
private Movie movie;
```
- **`@ManyToOne`**: many shows → one movie. The Java side of the foreign key. `show.getMovie()` returns a `Movie` object, not a number.
- **`@JoinColumn(name = "movie_id")`**: which column in `shows` holds the link.
- **`optional = false`**: matches `NOT NULL`; Hibernate can use an inner join.
- **`fetch = LAZY`**: don't load the movie until someone uses it.
  - JPA's **default for `@ManyToOne` is EAGER** (always load it). A well-known trap: every show query drags its movie along, even when nobody needs it, and it often causes N+1 behind your back.
  - Most teams set **LAZY everywhere** and load related data explicitly per query (12.5).
- Like `Movie`: `protected Show() {}` for JPA, no `setId`, `toMoney()` still keeps 2 decimals.
- *Why not `@OneToMany List<Show> shows` on `Movie` too?* Not needed yet. A two-way link means keeping both sides in sync, and a movie could have thousands of shows. Ask the repository instead.

### 12.4 How LAZY works: the proxy

When Hibernate loads a show row, the row already contains `movie_id = 1`. With LAZY it doesn't query `movies`. It puts a **proxy** in the `movie` field: a fake subclass (`Movie$HibernateProxy`, generated at runtime) that knows **only the id**.

**Tested (28 Dec 2026), scratch copy without `@EntityGraph`:**
```
show.getMovie().getId()       → 1        (initialized=false, class=Movie$HibernateProxy)
show.getMovie().getDurationMinutes() → LazyInitializationException: Could not initialize proxy [Movie#1] - no session
```
- `getId()` works: the proxy already has the id from the `movie_id` column. No query needed.
- `getDurationMinutes()` needs the real row → the proxy must run a `select` → but the database session is already closed (the repository call ended, and `open-in-view=false`) → **exception → 500**.

### 12.5 The two classic problems, and the fix: `@EntityGraph`

**Problem 1: `LazyInitializationException`** (12.4): the data is needed after the session closed.

**Problem 2: N+1 queries.** If the session stays open (e.g. `@Transactional` on the service, or `open-in-view=true`), each proxy loads itself when touched: **1** query for the shows, then **1 more per movie**.

**Tested (28 Dec 2026), scratch copy, no `@EntityGraph`, `@Transactional` on `create`:** theatre PVR has 3 shows of 3 different movies; the clash check for a 4th show ran:
```
select ... from movies where id=?          -- findMovieOrThrow (movie 1)
select ... from shows where theatre=?      -- 1 query: the 3 shows
select ... from movies where id=?          -- movie 2 (lazy load)
select ... from movies where id=?          -- movie 3 (lazy load)
insert into shows ...
```
- Movie 1 wasn't loaded again: it was already in the **persistence context** (11.8 Q3). N = number of **different** movies.
- 100 shows of 50 movies → 51 queries, each a network round trip to the database (~0.5–1 ms). This is the most common ORM performance bug.

| Fix | What it does | Tradeoff |
|---|---|---|
| `fetch = EAGER` | always load the movie | loads it even when not needed; can still be N+1 for lists |
| `@Transactional` / `open-in-view=true` | keep the session open | no exception, but **N+1** (above) |
| JPQL `JOIN FETCH` (`@Query("select s from Show s join fetch s.movie where ...")`) | one JOIN query | you write the query by hand |
| **`@EntityGraph(attributePaths = "movie")`** ✅ | one JOIN query, on a derived query method | none here; you choose per query what to load |

**With `@EntityGraph`, on your app:** listing a movie's shows is **one** query:
```sql
select ... from shows s1_0 join movies m1_0 on m1_0.id=s1_0.movie_id where s1_0.movie_id=? order by s1_0.start_time
```
**[Topic: N+1 query problem, JOIN FETCH, @EntityGraph]**: one of the most asked JPA interview questions.

### 12.6 The repository: [ShowRepository](../src/main/java/com/lakshya/bms/repository/ShowRepository.java)

```java
public interface ShowRepository extends JpaRepository<Show, Long> {
    @EntityGraph(attributePaths = "movie") List<Show> findByMovieIdOrderByStartTime(Long movieId);
    @EntityGraph(attributePaths = "movie") List<Show> findByTheatre(String theatre);
    @EntityGraph(attributePaths = "movie") Optional<Show> findWithMovieById(Long id);
    long countByMovieId(Long movieId);
}
```
**Derived queries:** Spring Data reads the **method name** at startup and writes the query.

| Method | SQL it becomes |
|---|---|
| `findByMovieIdOrderByStartTime(1)` | `WHERE movie_id = ? ORDER BY start_time` (`MovieId` = the `movie` field, then its `id`) |
| `findByTheatre("PVR")` | `WHERE theatre = ?` |
| `findWithMovieById(1)` | `WHERE id = ?`: words between `find` and `By` are ignored; `WithMovie` just tells the reader the movie comes along |
| `countByMovieId(1)` | `SELECT count(*) ... WHERE movie_id = ?`: no rows loaded |

- A typo (`findByTheater`) **fails at startup**, not at runtime: good.
- *Tradeoff:* long names get ugly (`findByTheatreAndStartTimeBetweenOrderByStartTime`). Then use `@Query` with JPQL.
- `InMemoryShowRepository` deleted.

**[Topic: Spring Data derived queries, JPQL, @Query]**

### 12.7 Services and DTOs

**[ShowService](../src/main/java/com/lakshya/bms/service/ShowService.java)**
- `create`: find movie or 404 → clash check → `new Show(movie, ...)` (a `Movie` object now, not an id) → `save`.
- `findByMovie`: `existsById` → 404 if the movie is missing (not an empty list) → `findByMovieIdOrderByStartTime`. The Java `sort()` is gone; Postgres sorts.
- `findById`: `findWithMovieById` → the movie comes in the same query.
- The 2B "orphan show" problem (a show pointing to a deleted movie) **can't happen anymore**: the FK makes it impossible.

**[ShowClashChecker](../src/main/java/com/lakshya/bms/service/ShowClashChecker.java)**
- `durationOf()` and the `MovieRepository` dependency are gone. Before, it ran **one extra query per show** to get each movie's length: a hidden N+1. Now `findByTheatre` brings the movies in the same JOIN, and `other.getMovie().getDurationMinutes()` costs nothing.

**[MovieService](../src/main/java/com/lakshya/bms/service/MovieService.java)** `delete`: `showRepository.countByMovieId(id)` → one `count(*)` instead of loading every show into memory just to call `.size()`.

**[ShowResponse](../src/main/java/com/lakshya/bms/dto/ShowResponse.java)**: `show.getMovie().getId()` and `getStartTime().plusMinutes(getMovie().getDurationMinutes())`. It needs the movie loaded, which is why every repository method that feeds it has `@EntityGraph`.

**[ShowRequest](../src/main/java/com/lakshya/bms/dto/ShowRequest.java)**: `@Size(max = 100)` on `theatre`, to match `VARCHAR(100)` (same reason as 11.4 step 4).

### 12.8 The database safety net: [GlobalExceptionHandler](../src/main/java/com/lakshya/bms/exception/GlobalExceptionHandler.java)

```java
@ExceptionHandler(DataIntegrityViolationException.class)
public ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex) {
    return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ErrorResponse(409, "Request conflicts with existing data"));
}
```
- Spring turns any Postgres constraint error (foreign key, `CHECK`, `NOT NULL`, `UNIQUE`) into `DataIntegrityViolationException`.
- Without this handler: **500** with an ugly body.
- **Generic message on purpose.** The raw error says `violates foreign key constraint "shows_movie_id_fkey" on table "shows"`: table and constraint names help an attacker map your database. Log details on the server, send the client a safe message. **[Topic: information leakage in error messages]**

**Two layers, on purpose (defence in depth):**

| Layer | Job | When it's the one that fires |
|---|---|---|
| Java check in `MovieService.delete` | **friendly** message: "it has 2 show(s). Delete them first." | almost always |
| Foreign key in Postgres | **guarantee**: nothing can break the rule | the cases Java misses: two requests racing (a show created between the count and the delete), a bug, SQL typed in DBeaver |

**Tested (scratch copy, Java check removed):** `DELETE /movies/1` → Postgres refused → `409 "Request conflicts with existing data"`, movie not deleted. Also tested directly in SQL: `DELETE FROM movies WHERE id = 1` → `violates foreign key constraint`.

### 12.9 One request traced: `GET /movies/1/shows`

1. Controller → `ShowService.findByMovie(1)`
2. → `movieRepository.existsById(1)` → `select count(*) from movies where id=?` → true (false → 404)
3. → `showRepository.findByMovieIdOrderByStartTime(1)` → borrow a Hikari connection → **one** `select ... from shows join movies ... where movie_id=? order by start_time` → Postgres uses `idx_shows_movie_id` (once the table is big enough) → each row becomes a `Show` with a **real** `Movie` (not a proxy) → session closes, connection returns to the pool
4. → `ShowResponse.from(show)` for each: `endTime = startTime + 166 min`: no session needed, the movie is already loaded
5. → `200` + JSON list, INOX 18:00 before PVR 21:30

**2 queries total, however many shows.** Without `@EntityGraph`: step 4 throws `LazyInitializationException` → 500.

### 12.10 Verified results (28 Dec 2026, on your app)

| Check | Result |
|---|---|
| Startup | Flyway applied **V2 only**; `flyway_schema_history` shows V1 + V2, both success |
| `POST /movies/1/shows` PVR 21:30, ₹350 | `201`, id 1 (from Postgres), `endTime` 00:16, `350.00` |
| `POST` INOX 18:00, ₹299.5 | `201`, id 2, `endTime` 20:46, `299.50` |
| `GET /movies/1/shows` | INOX first, then PVR: sorted by the database |
| `DELETE /movies/1` | `409` "Cannot delete movie 1: it has 2 show(s). Delete them first." |
| `\d shows` | FK `shows_movie_id_fkey`, `idx_shows_movie_id`, `idx_shows_theatre_start_time`, `shows_price_check` |
| **Restart** (verified: process started 00:47:14) → list again | both shows still there |

Scratch tests also passed: clash `409`, length change `409`, long theatre `400`, movie 99 → `404`.

### 12.11 Quiz answers (Stage 3B): 1 right, 1 half right, 2 new lessons

**Q1. `DELETE FROM movies WHERE id = 1;` directly in DBeaver/psql?** → "error, movie 1 has 2 shows; it's important that nobody can directly do anything wrong to the DB" ✅
- Exactly. `ERROR: update or delete on table "movies" violates foreign key constraint "shows_movie_id_fkey"`.
- The Java check only protects requests that go **through the app**. The FK protects the data from **everyone**: a DBeaver session, a script, another service, a future bug. Rules that must never break belong in the database.

**Q2. Remove `@EntityGraph` from `findByMovieIdOrderByStartTime` and list shows?** → you said "N+1". **Half right.**
- **In our app: 500 `LazyInitializationException`** (tested). There's no open session when `ShowResponse` touches the movie (no `@Transactional`, `open-in-view=false`), so it fails instead of querying.
- **N+1 is what you'd get if the session were open** (`@Transactional`, or `open-in-view=true`). Tested: 3 shows of 3 movies → 1 + 2 extra queries (12.5).
- Small twist: for **one** movie's shows, all rows share the same movie, so it would be just 1 + 1 (the persistence context loads movie 1 once). Real N+1 hurts on lists that mix parents: `findByTheatre`, "all shows today".
- **`open-in-view=false` turned a silent performance bug into a loud error.** That's why we switched it off.

**Q3. 10,000 shows, no `idx_shows_movie_id`: what does Postgres do? With 3 shows, would it use the index?** → you asked "if there is no index, how can it be used?" Fair: the question had two separate parts.
- **Part 1, no index, 10,000 rows:** a **Seq Scan**: read all 10,003 rows, throw away 9,982. Tested: 0.218 ms vs 0.022 ms with the index (12.2). Also every movie delete scans all shows for the FK check.
- **Part 2, index exists, only 3 rows:** Postgres **ignores the index** and does a Seq Scan (tested). The table fits in one page, so one read beats index + table. The planner picks the cheapest plan from statistics.

**Q4. Why does `getMovie().getId()` work on an unloaded lazy movie, but `getDurationMinutes()` fails?** → you said "idk".
- The `shows` row already contains `movie_id`. Hibernate builds a **proxy** that holds only that id (tested: `initialized=false`, class `Movie$HibernateProxy`, `getId()` = 1).
- `getId()` → answered from the proxy, no database.
- `getDurationMinutes()` → needs the `movies` row → the proxy must query → session closed → `LazyInitializationException` (12.4).

**New topics (Stage 3):**
- [ ] Docker: containers, images, volumes, port mapping
- [ ] ORM, JPA vs Hibernate, Spring Data
- [ ] Connection pooling (HikariCP)
- [ ] Flyway migrations, schema drift, expand and contract
- [ ] Secrets via environment variables (12-factor)
- [ ] Prepared statements and SQL injection
- [ ] Persistence context, first-level vs second-level cache
- [ ] Foreign keys: `NO ACTION` / `RESTRICT` / `CASCADE` / `SET NULL`
- [ ] B-tree and composite indexes, leftmost prefix
- [ ] `EXPLAIN ANALYZE` and the query planner
- [ ] `@ManyToOne`, LAZY vs EAGER, Hibernate proxies
- [ ] `LazyInitializationException`, `open-in-view`
- [ ] N+1 queries, `JOIN FETCH`, `@EntityGraph`
- [ ] Spring Data derived queries, `@Query` / JPQL
- [ ] Defence in depth: app checks + database constraints
- [ ] Network interfaces, loopback, least exposure

---

## 13. Stage 3C: `@Transactional` (done 28 Dec 2026, commit `bf3b066`)

**Goal:** a request that writes several rows must happen **completely or not at all**. And learn what Spring and Hibernate do around every write.

### 13.1 The problem: half-done requests

**Real feature:** a theatre manager schedules a whole day in one request: 3 shows. Show 3 clashes.
- **Saved anyway (bad):** the client gets a 409, fixes show 3, sends all 3 again → shows 1 and 2 now clash with **themselves**. Half-done data, and the client can't easily tell what was saved.
- **Nothing saved (right):** the request either fully happens or doesn't happen at all.

That's a **transaction**: a group of SQL statements the database treats as **one unit**, ending in `COMMIT` (keep everything) or `ROLLBACK` (undo everything).

| ACID | Meaning | In BMS |
|---|---|---|
| **A**tomicity | all or nothing | the batch of shows (13.4) |
| **C**onsistency | rules (FK, `CHECK`) hold at the end | no orphan show |
| **I**solation | how much concurrent transactions see of each other | the clash race (13.8 Q4, Stage 5) |
| **D**urability | once committed, it survives a crash | Postgres writes its log (WAL) to disk before saying OK |

**[Topic: ACID, transactions, WAL]**

### 13.2 What happened before: one transaction per repository call

- Spring Data puts `@Transactional` on its built-in methods (`save`, `findById`, `existsById`, …; `readOnly` for reads).
- So a service method calling `save` three times made **three separate commits**. Once committed, nothing undoes it.
- Our derived query methods (`findByMovieIdOrderByStartTime`, …) have **no** transaction at all: they run on a short session in autocommit mode (visible in the transaction log, 13.5).

**`@Transactional` on a service method** = **one** transaction for the whole method. Repository calls inside it **join** it ("Participating in existing transaction") instead of starting their own.
- Method returns normally → `COMMIT`.
- A `RuntimeException` (or `Error`) escapes → `ROLLBACK`.
- A **checked** exception escapes → **`COMMIT`** (13.8 Q2). Change it with `@Transactional(rollbackFor = Exception.class)`.

### 13.3 How it works: a proxy

Spring doesn't change your class. At startup it wraps `ShowService` in a **proxy**: an object with the same methods that the controller gets instead of yours.

```
controller → [proxy: BEGIN] → your createBatch() → [proxy: COMMIT, or ROLLBACK on RuntimeException]
```
- Only calls that **go through the proxy** get a transaction.
- A method calling **another method of the same class** (`this.create()`) skips the proxy → its `@Transactional` is **ignored**. That's **self-invocation** (13.8 Q3).
- Also ignored: `@Transactional` on `private` methods (the proxy can't override them).
- Same mechanism behind `@Cacheable`, `@Async`, Spring Security's `@PreAuthorize`. **[Topic: Spring AOP, proxies, self-invocation]**

### 13.4 The code

**1. [ShowBatchRequest](../src/main/java/com/lakshya/bms/dto/ShowBatchRequest.java)** (new):
```java
public record ShowBatchRequest(
        @NotEmpty @Size(max = 50)
        List<@NotNull @Valid ShowRequest> shows) {}
```
- **Why a record around the list:** a bare `List<ShowRequest>` body is validated by a different mechanism (method validation) that throws an exception our handler doesn't catch. Inside a record, errors come out as `shows[1].price` through the existing `MethodArgumentNotValidException` handler.
- **`List<@Valid ShowRequest>`**: annotations on the **type inside** the list = validate every element (container element validation).
- **`@Size(max = 50)`**: one transaction with 10,000 inserts would hold a database connection (and row locks) for a long time. Limit what one request can do.

**2. [ShowService](../src/main/java/com/lakshya/bms/service/ShowService.java)**
```java
@Transactional
public List<ShowResponse> createBatch(Long movieId, List<ShowRequest> requests) {
    Movie movie = findMovieOrThrow(movieId);
    for (int i = 0; i < requests.size(); i++) {
        try {
            result.add(ShowResponse.from(createShow(movie, requests.get(i))));
        } catch (ConflictException e) {
            throw new ConflictException("shows[" + i + "]: " + e.getMessage());
        }
    }
    ...
}
```
- `create` and `createBatch` share a **private** helper `createShow` (clash check + insert). They don't call each other: `createBatch` calling `this.create()` would be self-invocation (13.3).
- **Catch and re-throw** only adds *which* show failed. The exception still escapes, so the transaction still rolls back. Catching **without** re-throwing would end the method normally and **commit** half the batch.
- `shows[i]` uses the same 0-based style as the validation errors (`shows[1].price`).
- **The clash check sees earlier shows of the same batch.** With `IDENTITY` ids, `save()` runs the `INSERT` immediately (Hibernate needs the id), and later queries **in the same transaction** see those rows. Other transactions don't, until commit. Tested: a batch whose 2nd show overlaps its 1st → `409 shows[1]`.
- `@Transactional` also on `create` and `delete`: one method = one unit, one connection.
- **Reads stay without `@Transactional`.** Many teams use `@Transactional(readOnly = true)` on reads. Tradeoff: the session would stay open for the whole method, so a forgotten `@EntityGraph` would silently become N+1 instead of the loud `LazyInitializationException` from 12.4. We keep the loud error while learning.

**3. [MovieService](../src/main/java/com/lakshya/bms/service/MovieService.java)**: `@Transactional` on `create`, `update`, `delete`; `update` has **no `save()`** (13.6).

**4. [ShowController](../src/main/java/com/lakshya/bms/controller/ShowController.java)**: `POST /movies/{movieId}/shows/batch` → `201` + list.
- **No `Location` header:** it points to **one** new resource; a batch makes several. The body lists every new show with its id.
- *Why `/batch` and not an array posted to `/shows`?* One URL accepting two body shapes is confusing for clients and docs.

**5. [application.properties](../src/main/resources/application.properties)**: `logging.level.org.springframework.orm.jpa.JpaTransactionManager=DEBUG` prints every BEGIN / join / COMMIT / ROLLBACK.

### 13.5 Reading the transaction log

**A failed batch** (2nd show clashes), from the app log, shortened:
```
Creating new transaction with name [...ShowService.createBatch]: PROPAGATION_REQUIRED,ISOLATION_DEFAULT
Participating in existing transaction          ← findById joins
select ... from movies where id=?
select ... from shows join movies ... where theatre=?
Participating in existing transaction          ← save joins
insert into shows ...
select ... from shows join movies ... where theatre=?
Initiating transaction rollback                ← ConflictException escaped
Rolling back JPA transaction
```
- **`PROPAGATION_REQUIRED`** (the default): join a transaction if one exists, else start one. Others exist, e.g. `REQUIRES_NEW` (always a separate, inner transaction: used for audit logs that must be saved even if the main work fails). **[Topic: transaction propagation]**
- **`ISOLATION_DEFAULT`** = the database's default. Postgres: **`READ COMMITTED`** (13.8 Q4). **[Topic: isolation levels]**

**A `GET` list** (no `@Transactional`): `existsById` gets its own `readOnly` transaction (Spring Data's), then the derived query runs with no transaction line at all.

### 13.6 Dirty checking: `update` without `save()`

1. `findOrThrow` loads the movie **inside** the transaction → it's **managed**: Hibernate keeps a snapshot of the values it loaded.
2. The setters change only the Java object. No SQL yet.
3. At commit, Hibernate **flushes**: compares every field with the snapshot; something changed (**dirty**) → `UPDATE`.

**Tested, SQL per `PUT /movies/1`:**

| Code | Queries |
|---|---|
| Before (no transaction, `save()`) | `select` + `select` + `update` |
| After (`@Transactional`, no `save()`) | `select` + `update` |

- **Why the extra select before:** without a transaction, `findById`'s session closed right away, so the movie was **detached**. `save()` on a detached entity = `merge`: load the row again, copy the fields over, update.
- In the log the `update` appears **after** "Committing": the flush happens during commit.
- Hibernate updates **all** columns by default, not just the changed one (keeps one cached SQL statement per entity). `@DynamicUpdate` changes that.
- **Entity states:** **new** (`new Movie(...)`, Hibernate doesn't know it) → **managed** (saved or loaded inside an open session; changes tracked) → **detached** (session closed; changes ignored unless merged) → **removed**.
- **Trap:** inside a transaction, *any* setter on a managed entity gets saved, even one you meant as a temporary change. That's why the length check still runs **before** the setters (10.6): clear intent, and nothing to undo.

**[Topic: JPA entity states, dirty checking, flush, merge]**

### 13.7 Verified results (28 Dec 2026, on your app)

| Check | Result |
|---|---|
| Batch of 3, 3rd clashes with PVR 21:30 | `409 "shows[2]: Theatre PVR Orion Mall already has show 1 ..."` |
| List afterwards | only the 2 old shows: the 2 Cinepolis inserts were **rolled back** |
| Good batch of 2 | `201`, ids **5 and 6** |
| `PUT` title → "Dune: Part One" | `200`; `select title from movies` in Postgres shows the new title: written by dirty checking, no `save()` |
| Batch with a bad 2nd show | `400` `shows[1].price`, `shows[1].theatre` |

- **Ids 5 and 6, not 3 and 4:** the rolled-back inserts used 3 and 4. A rollback undoes rows, **never the sequence**. If it gave ids back, two concurrent transactions could get the same id. Never use ids as a count (also 11.7).
- **The 400 batch used no ids:** validation runs **before** the service, so no transaction started.
- Scratch copy also: empty list → `400 "shows must not be empty"`; movie 99 → `404`; a batch whose 2nd show overlaps its 1st → `409 shows[1]`.

### 13.8 Quiz answers (`@Transactional`): 3 right, 1 new lesson

**Q1. Remove `@Transactional` from `createBatch`, send the clashing batch?** → "adds the correct non-clashing shows, leaves the clashing one: half the request processed" ✅
- Every `save` is its own committed transaction; nothing can undo shows 0 and 1 when show 2 fails.

**Q2. A checked exception (`IOException`) after the inserts: rollback or commit?** → you said rollback. ❌ **Commit.**
- Tested: the client got `500`, the log said `Initiating transaction commit`, and **both shows stayed** in the database.
- **Spring's default:** roll back on `RuntimeException` and `Error` only. The reason is historical (EJB): a checked exception was seen as a "business outcome" the caller expects and handles, not a failure.
- **Fixes:** `@Transactional(rollbackFor = Exception.class)`, or (Spring's convention, and ours) use unchecked exceptions: `ConflictException`, `NotFoundException` all extend `RuntimeException`.
- A classic interview trap: "the request failed with 500 but the data was saved".

**Q3. `createBatch` without `@Transactional` calls `this.create()`, which has it. Rolls back?** → "no" ✅. Why, two reasons:
1. **Self-invocation:** `this.create()` doesn't go through the proxy, so its `@Transactional` is **ignored**. Tested: the log shows only `SimpleJpaRepository.findById` / `.save` transactions, never `ShowService.create`.
2. Even through the proxy, each `create` would start and commit **its own** transaction (`REQUIRED` with nothing to join). Still half-done.
- Tested: 409, but the 2 INOX shows **stayed**.
- **Fixes:** put `@Transactional` on the **outer** method (what we did), or move the inner method to another bean. Never rely on annotations of methods called on `this`.

**Q4. Two clashing POSTs at the same moment, `create` is `@Transactional`. Double booking stopped?** → "no" ✅. Why:
- Postgres runs at **`READ COMMITTED`**: each statement sees only data **committed** before it started.
- Request A: check (no clash) → insert (not committed yet). Request B, at the same time: check → **can't see A's uncommitted insert** → no clash → insert. Both commit.
- Tested with a 2 s pause between check and insert: **both `201`**, PVR 21:30 and 22:00 both saved: a double-booked screen.
- **A transaction gives atomicity, not protection from concurrent requests.** Fixes, Stage 5:
  - a database **exclusion constraint** (`EXCLUDE USING gist` on theatre + time range): Postgres itself refuses the second insert;
  - **locking**: `SELECT ... FOR UPDATE` on a theatre row, or a Postgres advisory lock, so requests for one theatre take turns;
  - **`SERIALIZABLE`** isolation: Postgres detects the conflict and fails one transaction; the app retries it.
- **[Topic: isolation levels (READ COMMITTED, REPEATABLE READ, SERIALIZABLE), lost updates, write skew]**

**New topics:**
- [ ] ACID, `COMMIT` / `ROLLBACK`, WAL
- [ ] Spring AOP proxies, self-invocation
- [ ] Rollback rules: unchecked vs checked, `rollbackFor`
- [ ] Propagation: `REQUIRED`, `REQUIRES_NEW`
- [ ] Isolation levels, write skew
- [ ] JPA entity states, dirty checking, flush, merge
- [ ] Container element validation (`List<@Valid T>`)
- [ ] `@Transactional(readOnly = true)` tradeoffs

---

## 14. Stage 4A: Theatres and Screens (done 28 Dec 2026, commit `8977c0c`)

**Goal:** stop using a typed-in theatre name. A show now belongs to a real **screen**, and a screen belongs to a real **theatre**.

### 14.1 The two problems this fixes

1. **Free text as an identity (10.5 Q1).** `"PVR Orion Mall"` and `"pvr orion mall "` were two different theatres, so the clash check missed them. Never use free text to identify something; use an id.
2. **A bug we hadn't hit yet: clashes per theatre, not per screen.** PVR Orion Mall has 11 screens, but our rule allowed only **one show at a time in the whole mall**. Real cinemas run many shows at once, one per screen.

**The Stage 4 plan:**

| Step | What |
|---|---|
| **4A** ✅ | Theatre + Screen tables; shows point to a screen |
| 4B | Seats: rows and numbers per screen, seat types and prices |
| 4C | Time zones per theatre |
| 4D | Bookings (Stage 5 then stops two people grabbing one seat) |

### 14.2 The design

```
theatres 1 ──< screens 1 ──< shows >── 1 movies
```
(one theatre has many screens, one screen has many shows, each show has one movie)

| Decision | Why | Tradeoff / alternative |
|---|---|---|
| Two tables, `@ManyToOne` at each step | the same pattern as Show → Movie (12.3) | — |
| Theatre name unique **per city** | PVR Orion Mall can exist in Bengaluru and Mumbai | a real system would also store an address |
| Screen name unique **per theatre** | every theatre has a "Screen 1" | — |
| Shows sorted by id for screens | text sorting puts "Screen 10" before "Screen 2" | a `display_order` column later |
| No DELETE for theatres/screens yet | the foreign keys would block it while shows exist | later step |

**Uniqueness that ignores letter case, enforced by Postgres:**
```sql
CREATE UNIQUE INDEX uq_theatres_name_city ON theatres (lower(name), lower(city));
CREATE UNIQUE INDEX uq_screens_theatre_name ON screens (theatre_id, lower(name));
```
- An **expression index** stores the result of `lower(name)`, not the raw text, so `'PVR ORION MALL'` collides with `'PVR Orion Mall'`.
- Tested with plain SQL on the scratch database: `duplicate key value violates unique constraint "uq_theatres_name_city"`.
- Two layers again (12.8): the Java check gives a friendly 409; the index is the guarantee, even for SQL typed in DBeaver.
- **One index, two jobs:** `uq_screens_theatre_name` starts with `theatre_id`, so by the **leftmost-prefix rule** (12.2) it also serves the foreign key lookups ("screens of theatre 3", and the FK check when a theatre is deleted). No separate `theatre_id` index needed.

**[Topic: expression indexes, unique constraints vs unique indexes]**

### 14.3 The migration: moving existing data, not deleting it

[V3__theatres_and_screens.sql](../src/main/resources/db/migration/V3__theatres_and_screens.sql): your database had 4 shows with typed-in names. A real migration **keeps data**.

| Step | SQL | Why this way |
|---|---|---|
| 1. Create `theatres`, `screens` + unique indexes | `CREATE TABLE ...` | |
| 2. One theatre per distinct name | `INSERT INTO theatres SELECT DISTINCT ON (lower(trim(theatre))) trim(theatre), 'Unknown' FROM shows ORDER BY lower(trim(theatre)), id` | case and spaces ignored; the oldest show's spelling wins; city unknown because the old data never had one |
| 3. One screen each | `INSERT INTO screens SELECT id, 'Screen 1' FROM theatres` | |
| 4. Add `screen_id` as **nullable** | `ALTER TABLE shows ADD COLUMN screen_id ... REFERENCES screens (id)` | you can't add a `NOT NULL` column to a table that has rows: the old rows have no value |
| 5. Fill it by matching names | `UPDATE shows SET screen_id = ... FROM screens JOIN theatres ... WHERE lower(theatres.name) = lower(trim(shows.theatre))` | `UPDATE ... FROM` = an update that joins other tables (Postgres syntax) |
| 6. Make it required | `ALTER COLUMN screen_id SET NOT NULL` | fails if any show didn't match: a built-in safety check |
| 7. Drop the old column | `DROP COLUMN theatre` | its index `idx_shows_theatre_start_time` goes with it |
| 8. New index for the clash check | `CREATE INDEX idx_shows_screen_id_start_time ON shows (screen_id, start_time)` | |

- **`DISTINCT ON (x) ... ORDER BY x, id`** (Postgres only): keep **one row per group**, the first one in the `ORDER BY`. Here: one row per lowercase name, the one with the lowest show id.
- **A bug that only messy test data found:** my first version used `min(trim(theatre))`. On a scratch copy with both `"PVR Orion Mall"` and `"pvr orion mall "`, it picked the **lowercase** one: Postgres's `en_US` sort order puts lowercase **before** uppercase. Always test migrations on data that looks like the worst real data, not the cleanest.

**Tested on data shaped like yours** (scratch: 5 old-style shows including the lowercase duplicate): 3 theatres, both PVR spellings → the same screen, every show got a `screen_id`.

**On your app (28 Dec 2026):** shows 1 (PVR → screen 3), 2 (INOX → screen 2), 5 and 6 (Cinepolis → screen 1). Same ids, times and prices.

### 14.4 The migration is all or nothing (transactional DDL)

- Postgres can run `CREATE` / `ALTER` / `DROP` **inside a transaction** (**transactional DDL**), and Flyway wraps each migration in one.
- **Tested:** I added `SELECT 1/0;` at the very end of V3 and started the app:
  - log: `Migration of schema "public" to version "3 - theatres and screens" failed! Changes successfully rolled back.`
  - no `theatres` table, the old `theatre` column untouched, no V3 row in `flyway_schema_history`;
  - then the correct V3 ran cleanly on the same database, with no manual cleanup.
- **MySQL can't do this:** each DDL statement commits on its own. A failure halfway leaves a half-migrated database (and Flyway marks it failed); you repair it by hand.

**[Topic: transactional DDL, Postgres vs MySQL]**

### 14.5 Backup before a data migration

```bash
mkdir -p ~/Desktop/bms-backups && docker exec bms-postgres pg_dump -U bms -d bms > ~/Desktop/bms-backups/before_v3.sql
```
- **`pg_dump`** writes the whole database (tables, indexes, data) as SQL that can be replayed. Checked: the file had `COPY public.shows` with the 4 old rows.
- It lives **outside the repo**: data never goes into git.
- **Restore** (if ever needed): drop and recreate the database, then `docker exec -i bms-postgres psql -U bms -d bms < ~/Desktop/bms-backups/before_v3.sql`.
- Real teams take an automatic snapshot before every deploy that changes data, and practise restoring it: a backup nobody has restored is only a hope.

**[Topic: pg_dump / pg_restore, backups, point-in-time recovery]**

### 14.6 The code, file by file

**Entities:** [Theatre](../src/main/java/com/lakshya/bms/entity/Theatre.java) (`id`, `name`, `city`, setters for both) and [Screen](../src/main/java/com/lakshya/bms/entity/Screen.java) (`@ManyToOne(fetch = LAZY, optional = false) Theatre theatre`, `name`). Same rules as `Movie`: `protected` empty constructor, no `setId`.

**[Show](../src/main/java/com/lakshya/bms/entity/Show.java):** `String theatre` → `@ManyToOne(fetch = LAZY, optional = false) @JoinColumn(name = "screen_id") Screen screen`.

**Repositories:**

| Method | SQL |
|---|---|
| `TheatreRepository.findByCityIgnoreCaseOrderByName(city)` | `WHERE upper(city) = upper(?) ORDER BY name` |
| `TheatreRepository.findByNameIgnoreCaseAndCityIgnoreCase(name, city)` | the duplicate check |
| `ScreenRepository.findByTheatreIdOrderById(id)` | screens of a theatre |
| `ScreenRepository.existsByTheatreIdAndNameIgnoreCase(id, name)` | duplicate screen check |
| `ScreenRepository.findWithTheatreById(id)` + `@EntityGraph("theatre")` | a screen with its theatre, one query |
| `ShowRepository.findByScreenId(id)` | the clash check, per screen now |
| `ShowRepository` graphs: `{"movie", "screen", "screen.theatre"}` | **nested** entity graph: follow screen, then its theatre |

Listing a movie's shows is still **one** query, now with 3 joins:
```sql
select ... from shows s1_0 join movies m1_0 on ... join screens s2_0 on ... join theatres t1_0 on ... where s1_0.movie_id=? order by s1_0.start_time
```

**DTOs:**
- `TheatreRequest(name ≤ 100, city ≤ 50)`, `ScreenRequest(name ≤ 50)`: sizes match the columns (11.4 step 4).
- `ShowRequest`: `theatre` → `@NotNull Long screenId`.
- `ShowResponse` now has `theatreId, theatreName, screenId, screenName`.
- `ScreenResponse(id, theatreId, name)`: uses `screen.getTheatre().getId()`, safe on a lazy proxy (12.4).

**[TheatreService](../src/main/java/com/lakshya/bms/service/TheatreService.java)**
- **`strip()`** on name and city: `"  pvr orion mall "` → `"pvr orion mall"`. Spaces *inside* still count (`"PVR  Orion"`); fine for now.
- **`checkNameFree(name, city, ownId)`** as an `Optional` chain:
  ```java
  theatreRepository.findByNameIgnoreCaseAndCityIgnoreCase(name, city)
          .filter(existing -> !existing.getId().equals(ownId))   // renaming a theatre to its own name is fine
          .ifPresent(existing -> { throw new ConflictException(...); });
  ```
- `update` uses dirty checking, no `save()` (13.6).
- **First Java streams:**
  ```java
  return theatres.stream().map(TheatreResponse::from).toList();
  ```
  - A **stream** is a pipeline: items flow one at a time through steps (`map` = convert, `filter` = keep some, `sorted`, …), then get collected (`toList()`).
  - `TheatreResponse::from` is a **method reference**, short for `t -> TheatreResponse.from(t)`.
  - Same result as a `for` loop with `result.add(...)`. *Tradeoff:* shorter and clearer for simple conversions; a plain loop is clearer when there's try/catch or an index (like `createBatch`).

**[TheatreController](../src/main/java/com/lakshya/bms/controller/TheatreController.java)**

| Endpoint | Success | Errors |
|---|---|---|
| `POST /theatres` | `201` + `Location: /theatres/{id}` | `400`, `409` duplicate |
| `GET /theatres?city=` | `200` (city optional, `@RequestParam(required = false)`) | |
| `GET /theatres/{id}` | `200` | `404` |
| `PUT /theatres/{id}` | `200` | `400`, `404`, `409` |
| `POST /theatres/{id}/screens` | `201` + `Location: /screens/{id}` | `400`, `404`, `409` duplicate screen |
| `GET /theatres/{id}/screens` | `200` | `404` |
| `GET /screens/{id}` | `200` | `404` |

`GET /screens/{id}` exists so the `Location` header points to a real URL.

**[ShowClashChecker](../src/main/java/com/lakshya/bms/service/ShowClashChecker.java):** `checkNewShow(Screen screen, ...)` and `findByScreenId`. Messages now say `"Screen 1, PVR Orion Mall already has show 1 ..."`. The rule itself is unchanged; only what it groups by changed.

**[ShowService](../src/main/java/com/lakshya/bms/service/ShowService.java):** `createShow` loads the screen (`findWithTheatreById`, 404 if missing), checks clashes on that screen, saves `new Show(movie, screen, ...)`.

**Two new exceptions:** `TheatreNotFoundException`, `ScreenNotFoundException` extend `NotFoundException`, so the existing handler already makes them 404s (the plan from 9.1 paying off: no handler change).

**404 or 422 for a bad `screenId` in the body?** The URL is fine; only a value inside the body points nowhere. Some APIs return **422 Unprocessable Content** for that. We return 404 to stay consistent ("this thing doesn't exist"). Either is defensible; be consistent.

### 14.7 Verified results (28 Dec 2026, on your app)

| Check | Result |
|---|---|
| Startup | `Migrating schema "public" to version "3 - theatres and screens"` |
| `GET /movies/1/shows` | all 4 old shows, now with `theatreName` + `screenName`; ids, times, prices unchanged |
| `GET /theatres` | Cinepolis, INOX Garuda, PVR Orion Mall, city `Unknown` |
| `PUT /theatres/3` city Bengaluru | `200` (sent twice: same result) |
| `POST /theatres` `"  pvr orion mall "`, `"bengaluru"` | `409 "Theatre PVR Orion Mall already exists in Bengaluru (id 3)"` (sent 3 times: same 409) |
| `POST /theatres/3/screens` Audi 2 | `201`, `Location: /screens/4` |
| Same again | `409 "Theatre 3 already has a screen named Audi 2"` |
| Show on Audi 2 (screen 4) at 21:30, same time as Screen 1 | **`201`**: the multiplex fix (id 7) |
| Show on Screen 1 (screen 3) at 22:00 | `409 "Screen 1, PVR Orion Mall already has show 1 ..."` |
| `\d shows` | `theatre` gone, `screen_id not null`, FK `shows_screen_id_fkey`, `idx_shows_screen_id_start_time` |
| Cities fixed with `PUT`, then `GET /theatres?city=bengaluru` | all 3 theatres |

Scratch copy also: screen 99 → `404`, missing `screenId` → `400`, theatre 99 → `404`, movie length change → `409` naming the screen and theatre, batch across two screens → `201`.

**Things noticed while testing:**
- **Repeated requests (idempotency).** The same `PUT` twice gave the same result: `PUT` is **idempotent**, so clients can retry it safely after a timeout. Hibernate's dirty check even skipped the second `UPDATE` (nothing changed). `POST` is **not** idempotent: without the unique rules, a retried "add screen" would have made a second "Audi 2". Unique constraints make retries harmless. **[Topic: idempotency, idempotency keys]**
- **Odd `__BeanDefinitions` / `__AotRepository` files** in `target/spring-aot/`: Spring Boot's **AOT** (ahead-of-time) processing works out the app's beans at build time and writes them as Java, for faster startup and GraalVM native images. Spring Data 4 also generates repository code this way. It's build output in `target/` (ignored by git); `./mvnw clean` removes it. **[Topic: Spring AOT, GraalVM native images]**
- **Ids keep their gaps:** the Audi 2 show got id 7 (3 and 4 were used by the rolled-back batch in 13.7).

### 14.8 Quiz answers (Stage 4A): 1 half right, 1 right in spirit, 2 new lessons

**Q1. V3 fails at `SET NOT NULL`. What state is the database in?** → you said "idk".
- **Exactly as before V3**: no `theatres`/`screens` tables, the old `theatre` column and all shows untouched, no V3 row in the Flyway history. Tested (14.4) with a failure at the very end.
- Why: Postgres **transactional DDL** + Flyway runs each migration in one transaction → `ROLLBACK` undoes the `CREATE TABLE`s, `INSERT`s, `ALTER`s, all of it.
- The app refuses to start (Flyway fails), so it never runs against a half-changed schema. Fix the SQL, restart, done.
- On MySQL: whatever ran before the error stays. Half-migrated, fixed by hand.

**Q2. Does the `(lower(name), lower(city))` index speed up `GET /theatres?city=Bengaluru`?** → you said "yup". ❌ **No, for two reasons.** Checked with `EXPLAIN` on your database (with `SET enable_seqscan = off` for that session, which pushes Postgres to use an index whenever it possibly can):

| Query | Plan |
|---|---|
| `WHERE upper(city) = upper('bengaluru')`: what `findByCityIgnoreCase` actually runs | **Seq Scan**, even when told to avoid one |
| `WHERE lower(city) = 'bengaluru'` | Index Scan, but cost 13.73: it walks the **whole** index |
| `WHERE lower(name) = ... AND lower(city) = ...` (the duplicate check) | Index Scan, cost 8.16: a direct lookup ✅ |

1. **The expression must match exactly.** The index stores `lower(city)`; Spring Data's `IgnoreCase` generates `upper(city)`. To Postgres those are different expressions, so the index is useless for that query.
2. **Leftmost prefix (12.2).** The index is sorted by `lower(name)` first, then `lower(city)`. Searching by city alone is like searching a phone book (sorted by surname) for everyone named "Rahul": Postgres 17 can only walk the whole index, not jump into it. (Postgres 18 adds "skip scan", which helps a little when the first column has few distinct values.)
- **Fix if city search gets slow:** `CREATE INDEX idx_theatres_city ON theatres (lower(city))` and a `@Query` that uses `lower(...)`, or store city in one normal form. With 3 theatres it doesn't matter; with 50,000 it would.
- **Lesson:** an index helps only queries whose `WHERE` matches its **leading columns** and its **exact expressions**. Always check with `EXPLAIN`.

**Q3. Why does `ScreenResponse` work without `@EntityGraph`, but `ShowResponse` needs one?** → "ScreenResponse has no foreign key, Show has FKs". **Half right:** the conclusion is right, the reason isn't.
- `Screen` **does** have a foreign key (`theatre_id`) and a lazy `Theatre`, just like Show.
- The difference is **what each response reads**:
  - `ScreenResponse` reads only `screen.getTheatre().getId()`. The lazy proxy already holds the id (it came from the `theatre_id` column), so no query is needed (12.4, 3B Q4).
  - `ShowResponse` reads `theatre.getName()`, `screen.getName()` and `movie.getDurationMinutes()`: real column values → real rows → they must be loaded. Without `@EntityGraph`: `LazyInitializationException`.
- If `ScreenResponse` added `theatreName`, it would need `findWithTheatreById` too.

**Q4. This V3 on 50 million live rows at BookMyShow?** → "updating that much data takes too long, the service is down longer". ✅ Right idea. What exactly goes wrong:
- **One giant `UPDATE` of 50M rows** in one transaction: locks every row it touches (bookings for those shows wait), writes 50M new row versions (Postgres never updates in place, so the table roughly **doubles** until vacuum cleans up), floods the WAL and replicas fall behind.
- **`SET NOT NULL`** scans the whole table while holding an **`ACCESS EXCLUSIVE`** lock: **no reads or writes** on `shows` until it finishes. That's the outage.
- **`DROP COLUMN theatre`** is quick (only marks the column dropped) but needs the same exclusive lock, and the **old app version**, still running during a rolling deploy, still reads `theatre` → errors.
- **`CREATE INDEX`** (without `CONCURRENTLY`) blocks writes while it builds.

**How it's done safely (expand and contract over several releases):**
1. Release 1: create the new tables; add `screen_id` **nullable** (instant); `CREATE INDEX CONCURRENTLY`.
2. The app writes **both** `theatre` and `screen_id` for new shows.
3. **Backfill in batches** (e.g. 10,000 rows per transaction, with pauses), so no long locks.
4. `ADD CONSTRAINT ... CHECK (screen_id IS NOT NULL) NOT VALID`, then `VALIDATE CONSTRAINT` (checks old rows without blocking writes); then `SET NOT NULL` can skip its scan.
5. Release 2: read only `screen_id`.
6. Release 3, weeks later: drop `theatre`.

**[Topic: zero-downtime migrations, Postgres lock levels, MVCC and VACUUM, CREATE INDEX CONCURRENTLY]**

**New topics (Stage 4A):**
- [ ] Expression indexes; why the expression must match the query
- [ ] `DISTINCT ON`, `UPDATE ... FROM`
- [ ] Transactional DDL (Postgres vs MySQL)
- [ ] `pg_dump` / restore, backups
- [ ] Java streams, method references, `Optional.filter` / `ifPresent`
- [ ] 404 vs 422 for references inside a request body
- [ ] Idempotency: `PUT` vs `POST`, idempotency keys
- [ ] Spring AOT
- [ ] Zero-downtime migrations, Postgres lock levels, MVCC / VACUUM

---

## 15. Stage 4B: Seat layouts (done 28 Dec 2026, commit `96775d7`)

**Goal:** every screen gets a seat layout: rows (A, B, … AA), seat numbers and a seat type. Bookings (4E) will point to **one exact seat**, so each seat is a real row with its own id.

**The Stage 4 plan changed.** Prices per seat type change how shows work, so they became their own step:

| Step | What |
|---|---|
| 4A ✅ | theatres + screens |
| **4B** ✅ | seat layout of each screen: rows, numbers, types |
| 4C | prices per seat type for each show (CLASSIC ₹250, RECLINER ₹600) |
| 4D | time zones per theatre |
| 4E | bookings |

### 15.1 The design

**The request is row by row; the server expands it into seats:**
```json
{"rows":[{"label":"A","seats":14,"type":"CLASSIC"}, {"label":"L","seats":8,"type":"RECLINER"}]}
```
→ seats A-1 … A-14, L-1 … L-8, one database row each.

| Decision | Why | Tradeoff / alternative |
|---|---|---|
| One row per seat in a `seats` table | bookings need a seat id to point to | 300 rows per screen (fine, and fast with batching, 15.3) |
| Layout is **set once** (a second one → `409`) | bookings will point to seats; changing seats later needs its own design | later: disable seats instead of deleting them |
| Seat types as a Java `enum`, stored as **text** | fixed list, checked by Java and by Postgres | a `seat_types` table would let each theatre name its own ("Royal Recliner"), at the cost of more tables |
| Column `row_label`, not `row` | `ROW` is a **reserved word** in SQL; using it as a name gives confusing errors | — |
| No aisles or gaps | keeps it simple | real seat maps have gaps (seats 1–4, gap, 5–12); add a column when needed |

**[V4__seats.sql](../src/main/resources/db/migration/V4__seats.sql):**
```sql
CREATE SEQUENCE seats_id_seq INCREMENT BY 50;
CREATE TABLE seats (
    id          BIGINT      PRIMARY KEY DEFAULT nextval('seats_id_seq'),
    screen_id   BIGINT      NOT NULL REFERENCES screens (id),
    row_label   VARCHAR(2)  NOT NULL CHECK (row_label ~ '^[A-Z]{1,2}$'),
    seat_number INTEGER     NOT NULL CHECK (seat_number BETWEEN 1 AND 100),
    seat_type   VARCHAR(20) NOT NULL CHECK (seat_type IN ('CLASSIC', 'PRIME', 'RECLINER')),
    CONSTRAINT uq_seats_screen_row_number UNIQUE (screen_id, row_label, seat_number)
);
ALTER SEQUENCE seats_id_seq OWNED BY seats.id;
```
- `~ '^[A-Z]{1,2}$'` is Postgres's **regex match**: one or two capital letters.
- **The unique constraint does two jobs:** no two "A-7" seats on one screen, and, because `screen_id` comes first (leftmost prefix, 12.2), it serves as the index for the foreign key. No separate `screen_id` index.
- `OWNED BY`: dropping the table also drops its sequence.
- No backup this time: V4 only **adds** a table and touches no existing data.

### 15.2 Enums: always `STRING`, never `ORDINAL`

```java
@Enumerated(EnumType.STRING)   // stores "RECLINER", not 2
private SeatType seatType;
```
JPA's default (`ORDINAL`) stores the enum's **position**. Add `GOLD` between CLASSIC and PRIME and old data silently changes meaning:

| Stored | Before (CLASSIC, PRIME, RECLINER) | After adding GOLD |
|---|---|---|
| 0 | CLASSIC | CLASSIC |
| 1 | PRIME | **GOLD** ❌ |
| 2 | RECLINER | **PRIME** ❌ |

No error, no warning, just wrong data (and later wrong prices). `STRING` stores the name, so reordering or adding values can't shift old rows. The database `CHECK` is the second layer: plain SQL with `'GOLD'` → `violates check constraint "seats_seat_type_check"` (tested). Renaming a value still needs a migration (`UPDATE seats SET seat_type = ...`).

**[Topic: JPA enum mapping, STRING vs ORDINAL, AttributeConverter]**

### 15.3 IDENTITY vs SEQUENCE: inserting 300 seats fast

**The problem:** a layout is hundreds of rows in one request.

- **IDENTITY** (movies, shows): Postgres creates the id **inside** the INSERT. Hibernate tracks every saved entity by its id, so it must send each INSERT immediately and read the id back. One statement at a time → **Hibernate turns batching off** for IDENTITY entities. 300 seats = 300 round trips.
- **SEQUENCE with `allocationSize = 50`**: Hibernate asks Postgres for ids **in blocks of 50** (one `nextval` call), assigns them in Java, and holds the INSERTs until it can send **50 in one JDBC batch**. 300 seats = 6 batches.

```java
@Id
@GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seat_id_gen")
@SequenceGenerator(name = "seat_id_gen", sequenceName = "seats_id_seq", allocationSize = 50)
private Long id;
```
```properties
spring.jpa.properties.hibernate.jdbc.batch_size=50
spring.jpa.properties.hibernate.order_inserts=true   # group INSERTs by table so batches stay full
```

**Measured on the scratch database** (300 seats per request, 4 screens, steady-state time; batches seen with `logging.level.org.hibernate.orm.jdbc.batch=TRACE`):

| Ids | JDBC batches | Time per 300 seats |
|---|---|---|
| IDENTITY (+ `batch_size=50`, which it can't use) | **0** | ~75–81 ms |
| SEQUENCE + `batch_size=50` ✅ | **24** for 1,200 seats (`Executing JDBC batch (50 / 50)`) | ~17–26 ms (about 4x faster) |
| + driver's `reWriteBatchedInserts=true` (merges a batch into one multi-row INSERT) | 24 | ~28 ms: no gain on localhost, left out |

- That was **localhost**, where a round trip costs microseconds. Over a real network (~1 ms each): IDENTITY ≈ 300+ ms vs ~6 ms of round trips.
- **`INCREMENT BY 50` must equal `allocationSize = 50`.** Hibernate assumes each `nextval` gives it a block of that size; if the numbers differ, ids can collide or jump.
- **The pooled optimizer and `last_value = 51`:** on start, Hibernate called `nextval` twice (1, then 51) and reserved ids **1–50**. The 28 seats used 1–28; 29–50 stay in the app's memory and are lost on restart (gaps are normal, like 13.7).
- **Safe with other writers:** a direct SQL insert takes the **next** `nextval` (101 now), always past Hibernate's reserved block, so they can't collide (tested on scratch).
- **Why not SEQUENCE everywhere?** Movies and shows are created one at a time; nothing to batch. Use SEQUENCE where you insert **many rows at once**.

**[Topic: IDENTITY vs SEQUENCE, JDBC batching, Hibernate pooled optimizer, reWriteBatchedInserts]**: a common JPA interview question.

### 15.4 The code, file by file

**[SeatType](../src/main/java/com/lakshya/bms/entity/SeatType.java):** `enum { CLASSIC, PRIME, RECLINER }`.

**[Seat](../src/main/java/com/lakshya/bms/entity/Seat.java):** SEQUENCE id (15.3), `@ManyToOne(fetch = LAZY, optional = false) Screen screen`, `rowLabel`, `seatNumber`, `@Enumerated(STRING) seatType`. Getters only, no setters: seats don't change once created.

**[SeatRepository](../src/main/java/com/lakshya/bms/repository/SeatRepository.java):**
```java
boolean existsByScreenId(Long screenId);

@Query("select s from Seat s where s.screen.id = :screenId "
        + "order by length(s.rowLabel), s.rowLabel, s.seatNumber")
List<Seat> findLayout(@Param("screenId") Long screenId);
```
- **Why `@Query`:** a method name can't say "order by the label's length". Text order would give A, AA, B…; length first gives A, B, … Z, AA.
- **JPQL** uses entity and field names (`Seat`, `s.rowLabel`), not table and column names; Hibernate turns it into SQL.
- `:screenId` is a **named bind parameter**, filled from `@Param`: still safe from SQL injection (11.5).

**DTOs:**
- [SeatRowRequest](../src/main/java/com/lakshya/bms/dto/SeatRowRequest.java): `@Pattern(regexp = "[A-Z]{1,2}") label`, `@Positive @Max(100) seats`, `@NotNull SeatType type`. The limits match the database CHECKs.
- [SeatLayoutRequest](../src/main/java/com/lakshya/bms/dto/SeatLayoutRequest.java): `@NotEmpty @Size(max = 50) List<@NotNull @Valid SeatRowRequest> rows` (same pattern as the show batch, 13.4).
- `SeatResponse(id, number, type)`, `SeatRowResponse(label, seats)`, `SeatMapResponse(screenId, totalSeats, seatsByType, rows)`: what a seat-selection page needs.

**[BadRequestException](../src/main/java/com/lakshya/bms/exception/BadRequestException.java)** + a handler in `GlobalExceptionHandler` → `400`. For rules annotations can't express because they compare items with each other ("row A appears twice").

**[SeatService](../src/main/java/com/lakshya/bms/service/SeatService.java)**, `@Transactional createLayout`:
1. Load the screen (404 if missing).
2. `existsByScreenId` → `409 "Screen 4 already has a seat layout"`.
3. Loop over rows: `if (!seenRows.add(row.label()))` → 400. `Set.add` returns `false` for a duplicate, so one line both checks and records.
4. Build every `Seat`, `saveAll(seats)` → batched INSERTs.
5. Re-read with `findLayout`. Inside the same transaction, Hibernate first **flushes** the pending INSERTs, then the query returns the seats sorted. One extra query, but the response always matches `GET`.

**The seat map with streams (`toSeatMap`):**
```java
Map<String, List<SeatResponse>> seatsByRow = seats.stream()
        .collect(Collectors.groupingBy(
                Seat::getRowLabel,                     // key: the row label
                LinkedHashMap::new,                    // keep rows in arrival (sorted) order
                Collectors.mapping(SeatResponse::from, Collectors.toList())));   // value: that row's seats

Map<SeatType, Long> seatsByType = seats.stream()
        .collect(Collectors.groupingBy(Seat::getSeatType,
                () -> new EnumMap<>(SeatType.class),   // keys in enum order: CLASSIC, PRIME, RECLINER
                Collectors.counting()));
```
- **`groupingBy`** = put items into buckets by a key, like SQL's `GROUP BY`.
- **`mapping`** converts each item while it goes into its bucket; **`counting`** counts the bucket instead.
- **`LinkedHashMap`** remembers insertion order; a plain `HashMap` orders by hash (see 15.6 Q4).
- **`EnumMap`** is a map made for enum keys: fast (an array inside) and always in the enum's order.

**[SeatController](../src/main/java/com/lakshya/bms/controller/SeatController.java):**

| Endpoint | Success | Errors |
|---|---|---|
| `POST /screens/{id}/seats` | `201` + `Location: /screens/{id}/seats` + the seat map | `400` (validation, duplicate row), `404` screen, `409` layout exists |
| `GET /screens/{id}/seats` | `200` (an empty screen gives `totalSeats: 0`) | `404` |

### 15.5 Verified results (28 Dec 2026, on your app)

| Check | Result |
|---|---|
| Startup | V4 applied (version 4, "seats", in `flyway_schema_history`) |
| First curl, sent while the app was still restarting | **empty output**: nothing on port 8080 yet, and `-s` hides curl's "Failed to connect" error. Use `-sS` (silent, but **S**hows errors) |
| Layout for screen 4 (Audi 2), rows sent as L, A, B, C, AA, Z | `201`, `totalSeats: 28`, rows **A, B, C, L, Z, AA**, `{"CLASSIC":18,"PRIME":6,"RECLINER":4}` |
| Seat ids | row L got ids 1–4, A got 5–10, AA 23–25: ids follow **insert order** (request order); display order comes from the `ORDER BY`. Never sort by id for meaning |
| Second layout for screen 4 | `409 "Screen 4 already has a seat layout"` |
| Row A twice (screen 3) | `400 "Row A appears more than once"`, nothing saved |
| `{"label":"a1","seats":0}` | `400` with `rows[0].label`, `rows[0].seats`, `rows[0].type` |
| `\d seats` | 3 CHECKs (Postgres shows `IN (...)` as `= ANY (ARRAY[...])`), `uq_seats_screen_row_number`, FK `seats_screen_id_fkey`, `id` default `nextval('seats_id_seq')` |
| `select last_value from seats_id_seq` | `51` (15.3) |

Scratch copy also: screen 99 → `404` (POST and GET), empty `rows` → `400`, plain-SQL duplicate seat → `uq_seats_screen_row_number` violation.

**Things noticed:**
- **Duplicate row check vs the database:** without `seenRows`, the second row A would still fail at `saveAll` (unique constraint) as a generic `409`. The Java check isn't for safety; it's for a **clear message and the right status** (the request is wrong by itself → 400, not a conflict with stored data → 409).
- **The same check-then-act race as 13.8 Q4:** two layout POSTs at once for an empty screen can both pass `existsByScreenId`. If they share a seat (both have A-1), the unique constraint rejects one and its whole transaction rolls back. If they share none (one sends only row A, the other only B), both succeed → a mixed layout. Stage 5 fixes it with locking.
- **Lowercase enum values:** `"type":"prime"` or `"GOLD"` → `400 "Request body is missing or is not valid JSON"`. Jackson matches enum names exactly, and our handler gives one generic message for every unreadable body (8.3). See 15.6 Q3.

### 15.6 Quiz answers (Stage 4B): 0.5 of 4

**Q1. `ORDINAL`, then `GOLD` added between CLASSIC and PRIME: what happens to existing seats?** → "nothing should happen". ❌ Nothing changes **in the database**, which is exactly the problem: the stored 1s now read as GOLD and the 2s as PRIME (table in 15.2). Silent corruption. One-liner: **"ORDINAL breaks on reorder."**

**Q2. IDENTITY ids + `batch_size=50`: how many INSERT round trips for 300 seats?** → "6". ❌ **300.** Hibernate must know each entity's id the moment it's saved, and with IDENTITY only the INSERT itself produces it, so every INSERT goes out alone and batching is silently disabled. Measured: 0 batches (15.3). One-liner: **"IDENTITY disables batching."**

**Q3. Why does `"type":"prime"` fail, and what's weak about the message?** → "the enum value is uppercase; it could say 'did you mean PRIME'". ✅ Half.
- Jackson turns JSON text into an enum by **exact name match** (case-sensitive), before validation runs.
- Weak message: it doesn't say **which field** or **what's allowed**. Better: `rows[0].type: "prime" is not one of CLASSIC, PRIME, RECLINER`.
- Two fixes: (a) in the handler, look inside the `HttpMessageNotReadableException` for Jackson's `InvalidFormatException` (it knows the field path, the bad value and the target type) and build that message; (b) accept any case with Jackson's `ACCEPT_CASE_INSENSITIVE_ENUMS`. Tradeoff: friendlier but a looser API.

**Q4. A plain `groupingBy(Seat::getRowLabel)` without `LinkedHashMap::new`?** → "idk". It uses a **HashMap**, which orders keys by their hash bucket, not by arrival:

| Label | `hashCode()` | Bucket (of 16) |
|---|---|---|
| AA | 2080 | **0** |
| A | 65 | 1 |
| B | 66 | 2 |
| C | 67 | 3 |
| Z | 90 | 10 |
| L | 76 | 12 |

→ rows come back **AA, A, B, C, Z, L**, wasting the SQL sort. Seats inside a row stay sorted (each value is a list). Never rely on `HashMap` order; it can also change as the map grows.

**New topics (Stage 4B):**
- [ ] JPA enum mapping: `STRING` vs `ORDINAL`, `AttributeConverter`
- [ ] SQL reserved words; Postgres regex `~`
- [ ] IDENTITY vs SEQUENCE, `allocationSize`, pooled optimizer
- [ ] JDBC batching: `batch_size`, `order_inserts`, `reWriteBatchedInserts`
- [ ] JPQL `@Query`, named parameters, flush before query
- [ ] `Collectors.groupingBy` / `mapping` / `counting`, `LinkedHashMap`, `EnumMap`, `HashMap` ordering
- [ ] Better errors for bad enum values (`InvalidFormatException`)

---

## 16. Stage 4C: Prices per seat type (done 30 Dec 2026, commit `c214954`)

**Goal:** a recliner costs more than a classic seat, and the same seat can cost different amounts at different shows (a 10 am show is cheaper than Saturday night). So the price belongs to **show + seat type**, not to the show alone (the old single `shows.price`) or to the seat.

### 16.1 The design

**New table [`show_prices`](../src/main/resources/db/migration/V5__show_prices.sql):**
```sql
CREATE TABLE show_prices (
    show_id   BIGINT       NOT NULL REFERENCES shows (id) ON DELETE CASCADE,
    seat_type VARCHAR(20)  NOT NULL CHECK (seat_type IN ('CLASSIC', 'PRIME', 'RECLINER')),
    price     NUMERIC(7,2) NOT NULL CHECK (price > 0),
    PRIMARY KEY (show_id, seat_type)
);
```
| Decision | Why | Tradeoff / alternative |
|---|---|---|
| Primary key `(show_id, seat_type)` | one price per type per show; `show_id` first, so it's also the FK index (leftmost prefix, 12.2) | — |
| **`ON DELETE CASCADE`** | a price means nothing without its show; it's part of the show | In 10.2 we **blocked** deleting a movie with shows, because shows matter on their own (bookings later). Cascade only for things that are truly parts of the parent |
| `@ElementCollection` Map in Java, not a new entity | prices have no id or life of their own | nothing else can point to one price row; less control over SQL |
| Prices must match the screen's seat types **exactly** | no unpriced seats, no prices for seats that don't exist | — |
| `PUT /shows/{id}/prices` to change them | admins adjust prices; `PUT` = the full new set | later, bookings must **copy** the price they paid, so a price change can't rewrite old bookings |

### 16.2 `@ElementCollection`: a collection of values, not entities

[Show.java](../src/main/java/com/lakshya/bms/entity/Show.java):
```java
@ElementCollection
@CollectionTable(name = "show_prices", joinColumns = @JoinColumn(name = "show_id"))
@MapKeyEnumerated(EnumType.STRING)   // map key stored as "RECLINER"
@MapKeyColumn(name = "seat_type")
@Column(name = "price")
private Map<SeatType, BigDecimal> prices = new EnumMap<>(SeatType.class);
```
| Option | Good | Bad |
|---|---|---|
| **`@ElementCollection` Map** ✅ | `show.getPrices().get(RECLINER)` reads naturally; Hibernate saves and deletes the rows with the show; no extra class or repository | other tables can't reference one price; Hibernate decides the SQL |
| `ShowPrice` entity (`@OneToMany`) | can be referenced, full control | an extra entity, repository and composite key for what is just a value |

**Rule of thumb:** no identity of its own + always loaded and saved with its parent → `@ElementCollection`. Other things need to point to it → entity.

- **LAZY by default**, like `@ManyToOne(LAZY)`: loaded only when read.
- **`getPrices()` returns `Collections.unmodifiableMap(...)`**: callers can read but can't `put` directly and skip `toMoney`. Every change goes through `replacePrices`.
- **`ShowResponse` copies it into an `EnumMap`**: a map Hibernate loads has no fixed order; the response is always CLASSIC, PRIME, RECLINER.

**[Topic: @ElementCollection vs @OneToMany, value types vs entities]**

### 16.3 How Hibernate writes collection changes (measured)

Changing only the CLASSIC price of show 7, SQL from the scratch log:

| Code in `replacePrices` | SQL sent |
|---|---|
| `prices = new EnumMap<>(...)`: assign a **new** map | `delete from show_prices where show_id=?` + **3** `insert`s |
| `prices.clear()` + `put(...)`: change the **same** map ✅ | **1** `update show_prices set price=? where show_id=? and seat_type=?` |
| Same prices sent again | **no SQL** (dirty checking found nothing changed) |

- Hibernate keeps a **snapshot** of the collection it loaded. Same map object → it compares and writes only the difference. A new map object → it can't compare, so it deletes all rows and re-inserts.
- **Lesson:** never replace a managed collection; change it in place.
- Creating a show: `insert into shows` (IDENTITY, sent at once), then 3 `insert into show_prices` at flush.
- Deleting a show through the app: Hibernate first runs `delete from show_prices where show_id=?`, then `delete from shows`. (The database cascade is the safety net for plain SQL.)

**[Topic: Hibernate collection snapshots, PersistentMap, dirty checking of collections]**

### 16.4 The rule: prices must match the screen's seats

```java
Set<SeatType> onScreen = seatRepository.findSeatTypesByScreenId(screen.getId());
// JPQL: select distinct s.seatType from Seat s where s.screen.id = :screenId
```
| Case | Status | Message |
|---|---|---|
| Screen has no seats yet | **409** | `Screen 2, Cinepolis has no seat layout yet; add seats before scheduling shows` |
| A type the screen has is missing | **400** | `prices missing for [RECLINER]: Audi 2, PVR Orion Mall has those seats` |
| A type the screen doesn't have | **400** | `Screen 1, Cinepolis has no [PRIME] seats; remove those prices` |

- **409 or 400? Ask "could the exact same request succeed later?"** No layout: yes, once seats are added → the server's state is the problem → **409**. Missing price: no, the client must change its request → **400**. Same idea as 10.2.
- **Set difference with `EnumSet`:** `EnumSet.copyOf(onScreen)` then `removeAll(priced)` = "on the screen but not priced". `EnumSet` is the set version of `EnumMap`: fast, prints in enum order.
- The JPQL selects a **field** (`s.seatType`), so it returns enum values directly, not `Seat` objects.
- Prices are checked **before** clashes: cheaper (one small query) and about the request itself.
- Batch create now also catches `BadRequestException`, so a 400 says `shows[1]: ...`.

### 16.5 Validating every value in a map

[ShowRequest](../src/main/java/com/lakshya/bms/dto/ShowRequest.java) and [ShowPricesRequest](../src/main/java/com/lakshya/bms/dto/ShowPricesRequest.java):
```java
@NotEmpty(message = "prices are required")
Map<SeatType,
    @NotNull(message = "price is required")
    @DecimalMin(value = "0.0", inclusive = false, message = "price must be greater than 0")
    @Digits(integer = 5, fraction = 2, message = "price must have at most 5 digits and 2 decimals")
    BigDecimal> prices
```
- Annotations **inside** the type (`Map<SeatType, @NotNull ... BigDecimal>`) apply to **each value**, like `List<@Valid SeatRowRequest>` in 4B.
- Error keys name the map key: `prices[CLASSIC]`, `prices[PRIME]` (verified below).
- The price rules now appear twice. A custom `@Price` annotation (a **composed constraint**) could hold them once; worth it at the third copy.
- **A breaking API change:** an old client sending `"price": 300` gets `400 "prices are required"` (the unknown field is ignored, and `prices` is missing). Fine with one client; a real company with apps in users' phones would accept both for a while, or add `/v2/`. **[Topic: API versioning, backward-compatible changes]**

### 16.6 Loading prices: entity graphs with a collection

[ShowRepository](../src/main/java/com/lakshya/bms/repository/ShowRepository.java): `"prices"` added to the graphs of `findByMovieIdOrderByStartTime` and `findWithDetailsById`, **not** `findByScreenId` (the clash check never reads prices). Fetch only what each query needs.

- Listing your 5 shows stayed **one query**, now with a join to `show_prices`.
- **A join returns one row per child, with the parent repeated** (see 16.9 Q3). 5 shows × 2–3 prices = 12 rows; Hibernate merges them back into 5 `Show` objects (verified: 5 shows, no duplicates).
- **Two collections in one fetch = cartesian product:** 3 prices × 10 bookings = 30 rows for one show. Hibernate refuses some of these (`MultipleBagFetchException`).
- **Later (Stage 8, pagination):** `LIMIT` with a collection fetch is a trap. Hibernate can't page joined rows correctly, so it loads everything and pages in memory (warning `HHH90003004`). Batch fetching (`@BatchSize` / `default_batch_fetch_size`) fixes that.

**[Topic: fetch join + collections, cartesian product, pagination with collection fetch, batch fetching]**

### 16.7 The migration: move the data, and refuse to lose any

| Step | SQL | Why |
|---|---|---|
| 1. Create `show_prices` | `CREATE TABLE ...` | |
| 2. Copy each old price to every seat type the show's screen has | `INSERT INTO show_prices SELECT DISTINCT sh.id, se.seat_type, sh.price FROM shows sh JOIN seats se ON se.screen_id = sh.screen_id` | the join gives one row per **seat**; `DISTINCT` keeps one per show + type. Admins adjust later with `PUT` |
| 3. **Safety check** | `DO $$ ... RAISE EXCEPTION 'V5 stopped: shows % are on screens with no seat layout ...' ... $$` | a show whose screen has no seats got no rows; dropping `price` would lose it forever |
| 4. Drop the old column | `ALTER TABLE shows DROP COLUMN price` | |

- **`DO $$ ... $$`** runs a small piece of code (PL/pgSQL) inside the migration. `RAISE EXCEPTION` fails it. `string_agg(id::text, ', ' ORDER BY id)` joins the ids into one text.
- **Tested on a copy of your real data** (dumped from your local database into the scratch container):
  - your shows 1, 2, 5, 6 were on screens 1–3, which had no seats;
  - log: `V5 stopped: shows 1, 2, 5, 6 are on screens with no seat layout ...` → `Changes successfully rolled back`;
  - no `show_prices` table, `price` column intact, Flyway still at version 4; the app refused to start;
  - after adding layouts (with the 4B app), V5 applied cleanly.
- **Order matters:** if the new code is deployed first, V5 stops, the app won't start, and the API that adds seats isn't available. So: add layouts with the **old** app → back up → deploy the new code. Real deploys work the same way: prerequisites first, then the migration that depends on them.
- Same idea as `SET NOT NULL` in V3 (14.3): **a migration should fail loudly rather than lose data quietly.**

**[Topic: PL/pgSQL `DO` blocks, migration preconditions, deploy ordering]**

### 16.8 Verified results (30 Dec 2026, on your app)

| Check | Result |
|---|---|
| Step 0: layouts for screens 1–3 (old app) | Cinepolis 26 (CLASSIC 20, RECLINER 6), INOX 20 (CLASSIC 12, PRIME 8), PVR Screen 1 24 (10/10/4) |
| Backup | `~/Desktop/bms-backups/before_v5.sql`, 532 lines, all 5 shows with their old prices |
| Pasted code vs tested code | same (only import order and one comment differed) |
| V5 | applied; `shows` columns now `id, movie_id, start_time, screen_id` |
| `show_prices` | 12 rows: show 1 = 350 ×3, show 2 = 299.50 CLASSIC + PRIME, shows 5 and 6 = 250 CLASSIC + RECLINER, show 7 = 400 ×3 |
| New show on Audi 2, prices sent as RECLINER, CLASSIC, PRIME | `201`, id 8, `{"CLASSIC":250.00,"PRIME":350.50,"RECLINER":600.00}` |
| Missing RECLINER | `400 "prices missing for [RECLINER]: Audi 2, PVR Orion Mall has those seats"` |
| PRIME at Cinepolis | `400 "Screen 1, Cinepolis has no [PRIME] seats; remove those prices"` |
| `PUT /shows/7/prices` CLASSIC 280 | `200`, CLASSIC 400 → 280, others unchanged; sent again: same result, no SQL |
| `-5`, `350.123`, `null` | `400` with `prices[CLASSIC]`, `prices[PRIME]`, `prices[RECLINER]` |

Scratch copy also: screen without a layout → `409`; empty `prices` or old `"price"` field → `400 "prices are required"`; lowercase `"classic"` key → generic `400` (15.6 Q3); clash check still `409`; batch with a bad 2nd show → `400 "shows[1]: ..."` and nothing saved; `PUT` on show 99 → `404`; plain-SQL `DELETE` of a show → its price rows gone (cascade).

### 16.9 Quiz answers (Stage 4C): 1.5 of 4

**Q1. `"prices"` missing from the graph of `findByMovieIdOrderByStartTime`: what does `GET /movies/1/shows` return?** → "N+1". ½.
- `findByMovie` has no `@Transactional`, and `open-in-view=false`, so the session closes when the repository call returns. `ShowResponse.from` then reads the unloaded prices → `LazyInitializationException` → **500** (the same thing 3B saw for movies).
- Your answer is what happens **inside** a transaction: it works, but with N+1 (1 shows query + 1 price query per show).
- One-liner: **"LAZY + no session = LazyInitializationException; LAZY + session = N+1."**

**Q2. Show 7 deleted with plain SQL: what happens to its prices? Without `ON DELETE CASCADE`?** → "deleted; without cascade, stale rows stay". ½.
- With cascade: deleted ✅ (tested on scratch).
- Without it, **the DELETE is refused**: `violates foreign key constraint "show_prices_show_id_fkey"`. The default (`NO ACTION`) never lets a row point to a show that's gone. Orphan rows can't exist while the FK is there; that's your own 3B rule ("nobody can directly do anything wrong to the db").
- Through the app it works either way: Hibernate deletes the collection rows first.

**Q3. Show 7 (3 prices) loaded with the graph: how many rows, how many `Show` objects?** → "one row for the show + one per seat". ½.
- **3 rows, 1 `Show`.** A join gives one row **per price**, and each row repeats the show, movie, screen and theatre columns; there's no separate row for the show.
- The count is seat **types** priced (3), not seats (28).
- Hibernate sees id 7 three times and builds one `Show` with a 3-entry map. Two collections at once would multiply (16.6).

**Q4. Why is "no seat layout" a 409 but "price missing" a 400?** → "idk". See 16.4: could the **same** request work later? Yes → the server's state is the problem → 409. No → the request is wrong → 400.

**New topics (Stage 4C):**
- [ ] `@ElementCollection` vs `@OneToMany`, value types vs entities
- [ ] Hibernate collection snapshots: change in place, never replace
- [ ] `ON DELETE CASCADE` vs `NO ACTION`: when cascade is right
- [ ] Fetch join with a collection: row multiplication, cartesian product, pagination trap, batch fetching
- [ ] Type-use validation on map values; composed constraints
- [ ] PL/pgSQL `DO` blocks, migration preconditions, deploy ordering
- [ ] API versioning, backward-compatible changes
- [ ] 400 vs 409: "could the same request succeed later?"

---

## 17. Stage 4D: Time zones per theatre (done 31 Dec 2026, commit `0737e00`)

**Goal:** `startTime: 2027-01-10T21:30` means "21:30 **at the theatre**". With a theatre in New York, two "21:30" shows are 10.5 hours apart. Each theatre now has a time zone, so every show maps to an exact moment.

### 17.1 The bug this fixes

`@Future` on a `LocalDateTime` compares it with "now" **in the server's time zone**.
- **Tested** with the 4C code at 20:46 IST (10:16 in New York): a New York show at 12:00 today, 2 hours away there → `400 "startTime must be in the future"`. Wrongly rejected, because the server (IST) thought it was 20:46.
- The other direction (17.8 Q1): a server on AWS in **UTC** at 23:00 IST thinks it's 17:30, so it **accepts** a PVR show for 21:30 today, which started 1.5 hours ago.
- **Lesson:** never use the server's default time zone for business rules.

### 17.2 How to store a future show's time

| Option | Good | Bad |
|---|---|---|
| **Local time + the theatre's zone** ✅ | "21:30 at PVR" stays 21:30 even if a country changes its clock rules | to get the exact moment, combine with the zone |
| Exact moment only (UTC, `timestamptz` / `Instant`) | easy to sort and compare worldwide | if the rules change after saving, the stored moment shows the wrong local time (17.8 Q2) |
| Both | fast for both kinds of query | two columns to keep in sync |

**Rule of thumb:** future, human-scheduled events (shows, meetings, flights) → local time + zone. Things that already happened (payments, logs, "booked at") → exact moment in UTC. Bookings (4E) will use the second.

**[Topic: storing date-times: local + zone vs instant, `timestamptz`, tz database updates]**

### 17.3 Zone names, not offsets or abbreviations

[V6__theatre_time_zones.sql](../src/main/resources/db/migration/V6__theatre_time_zones.sql):
```sql
ALTER TABLE theatres ADD COLUMN zone_id VARCHAR(50) NOT NULL DEFAULT 'Asia/Kolkata';
ALTER TABLE theatres ALTER COLUMN zone_id DROP DEFAULT;
```
- The default fills your 3 existing theatres; dropping it forces every new theatre to state its zone.
- **Postgres 11+ adds a column with a constant default instantly** (no table rewrite): the safe version of 14.8 Q4's "add a NOT NULL column" problem.
- No backup: V6 only adds a column.

**Only IANA region names** like `Asia/Kolkata`, `America/New_York` (checked with `ZoneId.getAvailableZoneIds()`, ~600 names):

| Input | Why rejected |
|---|---|
| `IST` | means India, Israel **and** Ireland Standard Time; Java knows it only as a short alias |
| `+05:30` | a fixed **offset**: no daylight-saving rules (New York is −05:00 in winter, −04:00 in summer) |
| `India/Delhi` | looks right, but the real name is `Asia/Kolkata` (names are `Continent/City`, the zone's biggest city) |
| `asia/kolkata` | names are case-sensitive |

- `ZoneId.of("+05:30")` alone would accept offsets, so the list is checked first.
- Hibernate maps `java.time.ZoneId` to a text column by itself (no converter); `ddl-auto=validate` accepted it.
- **Breaking change:** `zoneId` is required in `POST` and `PUT /theatres`. `PUT` replaces the whole theatre, so leaving it out is a 400, not "keep the old value". An India-only app might default to `Asia/Kolkata`; being explicit avoids silently wrong times.

### 17.4 Daylight saving: times that don't exist, or exist twice

India has no daylight saving; New York does.

| Local time in New York | What happens | Our answer |
|---|---|---|
| 14 Mar 2027 02:30 | clocks jump 01:59 → 03:00: **never happens** | `400 "does not exist in America/New_York: the clocks jump forward that night"` |
| 7 Nov 2027 01:30 | clocks go back 01:59 → 01:00: **happens twice** | `400 "happens twice ... pick another time"` |
| 14 Mar 2027 02:30 at PVR | Kolkata never shifts | `201` |

```java
List<ZoneOffset> offsets = zone.getRules().getValidOffsets(start);   // 0 = gap, 2 = overlap, 1 = normal
```
Without the gap check, `atZone` would quietly **move** 02:30 to 03:30, and the show would start an hour late without anyone noticing.

**[Topic: DST gaps and overlaps, ZoneRules]**

### 17.5 "In the future" in the theatre's zone, with an injected `Clock`

[TimeConfig](../src/main/java/com/lakshya/bms/config/TimeConfig.java):
```java
@Configuration
public class TimeConfig {
    @Bean
    public Clock clock() { return Clock.systemUTC(); }
}
```
[ShowService.checkStartTime](../src/main/java/com/lakshya/bms/service/ShowService.java):
```java
if (!start.atZone(zone).toInstant().isAfter(clock.instant())) → 400 "has already passed at Cinepolis (Asia/Kolkata)"
```
- **`@Configuration` + `@Bean`**: register an object Spring should manage when you can't put `@Component` on its class (`Clock` is from the JDK). Any constructor asking for a `Clock` gets this one.
- **Why a `Clock` and not `Instant.now()`:** "now" becomes replaceable. Tests (Stage 8) can use `Clock.fixed(...)` to check "a show 1 minute ago is rejected" without depending on when the test runs.
- **UTC**: the same answer on your Mac or a server anywhere.
- `@Future` removed from `ShowRequest`; the check is a `BadRequestException`, so batches prefix it (`shows[0]: ...`).

**[Topic: @Configuration and @Bean, injecting a Clock, testable time]**

### 17.6 The response gets the exact moment

```json
"startTime":"2027-01-10T21:30:00", "zoneId":"Asia/Kolkata", "startsAt":"2027-01-10T21:30:00+05:30"
```
`startsAt` is an `OffsetDateTime` (local time + the offset that applies then). Any client can convert it to its user's time.

**Sorting across zones needs the exact moment.** In SQL, `start_time AT TIME ZONE zone_id` gives it (scratch, shown in UTC):

| Show | Local | Zone | Exact moment (UTC) |
|---|---|---|---|
| AMC 11 | 30 Dec 12:00 | New York | 30 Dec 17:00 |
| PVR 7 | 10 Jan 21:30 | Kolkata | 10 Jan **16:00** |
| AMC 9 | 10 Jan 21:30 | New York | 11 Jan **02:30** |

- Sorting by `start_time` makes 7 and 9 a tie; really PVR is 10.5 hours earlier.
- *Tradeoff:* "shows in the next 2 hours, worldwide" must compute that expression for every row, so an index on `start_time` can't help. If that query matters, store the exact moment too.
- Our lists are per movie and the clash check is per screen (one zone), so local time works for now.

### 17.7 Verified results (31 Dec 2026, on your app)

| Check | Result |
|---|---|
| Pasted vs tested code | same, except a leftover `import ...Future;` (removed before commit) |
| Startup | V6 applied; all 3 theatres `zoneId: "Asia/Kolkata"` |
| `GET /shows/7` | `"startsAt":"2027-01-10T21:30:00+05:30"` |
| `zoneId` `IST`, `+05:30`, `India/Delhi` | `400` each, nothing saved |
| AMC Empire 25, New York | theatre 4 (`America/New_York`), screen 5, 10 CLASSIC seats |
| Show at 21:30 on 10 Jan at AMC | `201`, show 9, `"startsAt":"2027-01-10T21:30:00-05:00"`: same local time as show 7, 10.5 hours later |
| 14 Mar 2027 02:30 at AMC | `400 "... does not exist in America/New_York ..."` |
| `T` = New York now + 2 h = `2026-12-30T17:00` | AMC `201` (show 10); Cinepolis `400 "has already passed at Cinepolis (Asia/Kolkata)"` (already 31 Dec 01:xx in India). The old `@Future` code would have rejected the AMC one too |
| `GET /movies/1/shows` | 1, 7, 9 for the 21:30 tie: by luck (17.8 Q3) |

Scratch copy also: `asia/kolkata` → `400`; missing `zoneId` on POST and PUT → `400`; 7 Nov 01:30 in New York → `400 "happens twice"`; 14 Mar 02:30 at PVR → `201`; batch with a past time → `400 "shows[0]: ..."`.

### 17.8 Quiz answers (Stage 4D): 1.5 of 4

**Q1. Old `@Future`, server in UTC, 23:00 IST, PVR show for 21:30 today?** → "accepted, AWS thinks it's 17:30". ✅ And that's the bug: in India the show started 1.5 hours ago. The new check converts with the theatre's zone (16:00 UTC < now 17:30 UTC) → 400.

**Q2. PVR show stored as the exact UTC moment, then India adopts daylight saving?** → "it will be correct". ❌
- Stored 16:00 UTC = 21:30 under the old rule (+05:30). Under the new summer rule (+06:30) the app shows **22:30**; people arrive an hour late.
- With local time + zone it stays "21:30 at PVR", and only `startsAt` changes (`+06:30`). Correct.
- Countries really do change rules at short notice (Egypt, Mexico, Kazakhstan…); Java and Postgres ship tz database updates for it.

**Q3. Sort by `start_time`: PVR's or AMC's 21:30 first?** → "whichever is earlier by moment should come first; not sure we sort by UTC". ½ (right principle).
- We sort by **local** time, so they **tie**. On your app: 1, 7, 9, which is **luck**: Postgres promises no order between tied rows.
- Real order: PVR (16:00 UTC) then AMC (02:30 UTC next day).
- Fixes: sort by `start_time AT TIME ZONE zone_id` (or store the moment) for the real order; always add a tiebreaker (`ORDER BY start_time, id`) for a stable one.

**Q4. Why can't the database stop `'Mars/Olympus'` like it stops `'GOLD'`?** → "because it's not a valid time zone". ❌ (true, but not why).
- `CHECK (seat_type IN (...))` works for **3 fixed values we own**. Zones are ~600 names that change with tz updates, and Java and Postgres each have their **own copy** (versions can differ).
- A `CHECK` can't run a subquery (`IN (SELECT name FROM pg_timezone_names)` isn't allowed).
- Options: check in Java ✅; a lookup table + FK (you maintain it); a trigger that tries `now() AT TIME ZONE zone_id` (ties you to Postgres's tz version).
- Lesson: the database enforces simple, stable rules; rules that depend on changing outside data often live in the app.

**New topics (Stage 4D):**
- [ ] Storing date-times: local + zone vs UTC instant; `timestamptz`
- [ ] IANA tz database, zone names vs offsets vs abbreviations; tz updates
- [ ] DST gaps and overlaps; `ZoneRules.getValidOffsets`
- [ ] Injecting a `Clock`; `@Configuration` + `@Bean`
- [ ] `AT TIME ZONE` in Postgres; sorting across zones
- [ ] Stable sorting: tiebreakers in `ORDER BY`
- [ ] Adding a column with a default (instant since Postgres 11)

---

## 18. Stage 4E: Bookings (done 31 Dec 2026, commit `69a54e7`)

**Goal:** customers pick seats for a show and pay a total. Three things must hold:
1. **A seat is sold only once per show**, even if two people click "Book" at the same moment.
2. **The price paid never changes**, even if the admin changes the show's prices later.
3. **A booking is all or nothing**: three seats → all three, or none.

### 18.1 The design

```
shows 1 ──< bookings 1 ──< booking_seats >── 1 seats
```
[V7__bookings.sql](../src/main/resources/db/migration/V7__bookings.sql):

| Table | Columns | Notes |
|---|---|---|
| `bookings` | `id`, `show_id`, `customer_name`, `total_amount NUMERIC(9,2)`, `booked_at TIMESTAMPTZ` | `UNIQUE (id, show_id)` (target of the composite FK); index on `show_id` |
| `booking_seats` | `id`, `booking_id`, `show_id` (copied), `seat_id`, `price NUMERIC(7,2)` | **`UNIQUE (show_id, seat_id)`**; composite FK `(booking_id, show_id)` → `bookings (id, show_id)` `ON DELETE CASCADE`; index on `booking_id` |

| Decision | Why | Tradeoff / alternative |
|---|---|---|
| `booked_at` is `TIMESTAMPTZ` ↔ Java `Instant`, from the `Clock` | something that **already happened** → exact moment in UTC (17.2) | — (Hibernate mapped `Instant` to `timestamptz` by itself; `validate` accepted it) |
| `total_amount` stored, though it could be summed | it's the **amount charged**; payments (Stage 7) will refer to it | a second copy of a fact; `addSeat` keeps it in step |
| `total_amount NUMERIC(9,2)` | 10 seats × 99,999.99 = 999,999.90 → 7 digits + 2 decimals | — |
| `bookings.show_id` has **no cascade** | a show with paid tickets must not disappear (10.2's reason for blocking) | admins can't delete such shows (cancelling comes in Stage 7) |
| `booking_seats` cascades from `bookings` | seat rows are parts of a booking | — |
| No index on `booking_seats.seat_id` | seats are never deleted, so that FK check never runs | — |
| Seat ids in the request, not labels ("A-7") | the seat map gives ids; ids can't be misspelled | — |
| `customerName` for now | users and login arrive in Stage 6 | — |

**Not in 4E, on purpose:** cancelling (Stage 7, see 18.8 Q4), booking status and payment (Stage 7), seat holds and a friendly race message (Stage 5).

### 18.2 The double-booking guarantee is a constraint, not Java

```sql
CONSTRAINT uq_booking_seats_show_seat UNIQUE (show_id, seat_id)
```
- **Tested with a real race** (scratch): a copy of the code with a 2-second pause after `checkNotBooked`, and two requests for C-4 and C-5 of show 8 at the same moment.
  - Both passed the Java check (no seat rows existed yet).
  - Ravi → `201`, booking 4.
  - Asha → `409 "Request conflicts with existing data"`. The log: `duplicate key value violates unique constraint "uq_booking_seats_show_seat"`. Her **whole** booking rolled back: no booking row, no seat rows, only a gap in the ids (3).
- **Compare with the show-clash race in 3C:** both requests got `201` and the data was wrong, because "no overlap in time" isn't a simple unique rule. Here it **is** a unique rule, so the database stops the race even though Java's check can't.
- **The Java check still matters, for the message:** `"Seats A-2 are already booked for show 7"` vs the generic text the race loser gets. Stage 5 makes the race message friendly too.

**[Topic: unique constraints as concurrency control; why a constraint beats a check]**

### 18.3 Why `booking_seats` repeats `show_id`, and how it stays correct

- `UNIQUE (show_id, seat_id)` can only use columns **in its own table**. `show_id` lives on `bookings`, so it's copied into `booking_seats` (**denormalization**: storing a fact twice).
- **The risk with copies:** a seat row could say show 8 while its booking is for show 7.
- **The fix, a composite foreign key:**
  ```sql
  FOREIGN KEY (booking_id, show_id) REFERENCES bookings (id, show_id)
  ```
  "This (booking, show) **pair** must exist in `bookings`", so the copy can't disagree. Its target needs a unique key on the same pair: `UNIQUE (id, show_id)` (unique anyway because `id` is, but Postgres needs it declared).
- Tested with plain SQL: `Key (booking_id, show_id)=(1, 8) is not present in table "bookings"`.
- "Is this seat on the show's screen?" is checked only in Java. More composite keys could enforce it, but seats never move between screens, so it isn't worth it.

**[Topic: denormalization done safely, composite foreign keys]**

### 18.4 The price is a snapshot

- `booking_seats.price` copies `show_prices` at booking time; `booked_at` records the moment. **Record facts as they were; don't recompute them later.**
- Tested on your app: booked A-1, A-2 (₹280) and L-1 (₹400) = 960 → changed CLASSIC to 999 → booking 1 still says 280, 280, 400 = **960**.

### 18.5 `@OneToMany` + cascade (4C used `@ElementCollection`)

[Booking.java](../src/main/java/com/lakshya/bms/entity/Booking.java):
```java
@OneToMany(mappedBy = "booking", cascade = CascadeType.ALL, orphanRemoval = true)
private List<BookingSeat> seats = new ArrayList<>();

public void addSeat(Seat seat, BigDecimal price) {
    seats.add(new BookingSeat(this, seat, price));
    totalAmount = totalAmount.add(price);
}
```
- Booking seats point to real `Seat` rows and have their own columns → **entities** ([BookingSeat](../src/main/java/com/lakshya/bms/entity/BookingSeat.java)), not plain values (16.2's rule of thumb).
- **`mappedBy = "booking"`**: `BookingSeat.booking` is the **owning side** (it owns the `booking_id` column). The list on `Booking` is only the reverse view; changing only the list wouldn't set the column.
- **`cascade = ALL`**: `bookingRepository.save(booking)` also inserts the seats; no `BookingSeat` save call.
- **`orphanRemoval`**: a seat taken out of the list is deleted.
- **`addSeat` is the only way in**: it sets both sides and the total, so they can't drift apart. `BookingSeat`'s constructor is **package-private** (no `public`), so only classes in `entity` can create one. `getSeats()` returns an unmodifiable list.
- SQL for a 3-seat booking: 3 reads (show + prices, `seats WHERE id IN (...)`, booked seat ids), then `insert into bookings` + 3 × `insert into booking_seats` (IDENTITY ids, so one at a time, which is fine for ≤ 10 seats).

**[Topic: @OneToMany mappedBy, owning side, cascade, orphanRemoval, package-private constructors]**

### 18.6 The rules and the code

**[BookingService.create](../src/main/java/com/lakshya/bms/service/BookingService.java)**, in order:

| Rule | Status | Example |
|---|---|---|
| Show exists | 404 | `Show not found with id 99` |
| Show hasn't started (theatre's zone + `Clock`) | 409 | `Show 11 has already started; bookings are closed` |
| No seat listed twice | 400 | `seatIds has the same seat more than once` |
| Seats exist | 404 | `Seats not found with ids [999]` (a bad id in the body → 404, as decided in 14.6) |
| Seats are on **this show's screen** | 400 | `Seats [52, 53] are not in Audi 2, PVR Orion Mall (where show 7 runs)` |
| Seats not booked yet | 409 | `Seats A-2 are already booked for show 7` |
| 1–10 seats, name required | 400 | validation |

- **Duplicates:** `new HashSet<>(seatIds).size() < seatIds.size()` → a set drops duplicates, so a smaller set means something was listed twice.
- **Missing seats:** `findAllById` silently skips unknown ids; compare counts, then collect the missing ones into a `TreeSet` (sorted) for the message.
- **Wrong screen:** `seat.getScreen().getId()` on a lazy proxy runs no query (12.4).
- `checkNotBooked` uses `select bs.seat.id from BookingSeat bs where bs.show.id = :showId`: selecting `bs.seat.id` reads the `seat_id` column directly, without joining `seats`.

**Sorting in Java:** [Seat.DISPLAY_ORDER](../src/main/java/com/lakshya/bms/entity/Seat.java), the same order as `findLayout`'s `ORDER BY`, for seats already in memory:
```java
public static final Comparator<Seat> DISPLAY_ORDER = Comparator
        .comparingInt((Seat seat) -> seat.getRowLabel().length())
        .thenComparing(Seat::getRowLabel)
        .thenComparingInt(Seat::getSeatNumber);
```
The ticket uses `Comparator.comparing(BookingSeat::getSeat, Seat.DISPLAY_ORDER)`: "compare booking seats by their seat, using that order". `Seat.getLabel()` gives `"A-7"`.

**DTOs with nested records:** [BookingResponse](../src/main/java/com/lakshya/bms/dto/BookingResponse.java) (the ticket) holds `record BookedSeat(...)`; [ShowSeatMapResponse](../src/main/java/com/lakshya/bms/dto/ShowSeatMapResponse.java) holds `Row` and `SeatStatus`. A **nested record** keeps a small helper type next to the only place it's used.

**[BookingController](../src/main/java/com/lakshya/bms/controller/BookingController.java):**

| Endpoint | Success | Errors |
|---|---|---|
| `GET /shows/{id}/seats` | `200`: prices, `totalSeats`, `availableSeats`, every seat with `available` | `404` |
| `POST /shows/{id}/bookings` | `201` + `Location: /bookings/{id}` + the ticket | 18.6 table |
| `GET /bookings/{id}` | `200`: the ticket (one query: booking + show + movie + screen + theatre + seats) | `404` |

**`ShowService.delete`** now refuses shows with bookings: `409 "Show 7 has 1 booking(s); it cannot be deleted"`. `ShowService` takes 7 dependencies now; a long constructor is a hint that a class does too much. Fine for now.

### 18.7 Verified results (31 Dec 2026, on your app)

| Check | Result |
|---|---|
| Pasted vs tested code | same (only the position of one import) |
| Startup | V7 applied |
| `GET /shows/7/seats` | 28 seats, 28 available, prices CLASSIC 280 / PRIME 400 / RECLINER 400 |
| Book seats `[6, 1, 5]` for show 7 | `201`, `Location: /bookings/1`, seats A-1, A-2, L-1 (sorted), total `960.00`, `bookedAt "2026-12-30T21:04:50Z"` (UTC; 31 Dec 02:34 in India) while `startsAt` keeps `+05:30` |
| Rahul: A-2 + B-1 for show 7 (sent twice) | `409 "Seats A-2 are already booked for show 7"`; B-1 not booked either (all or nothing) |
| A-1 + A-2 for show 8 (same screen) | `201`, booking 2: seats are booked **per show** |
| CLASSIC → 999, then `GET /bookings/1` | still 280, 280, 400 = 960 |
| `DELETE /shows/7` | `409 "Show 7 has 1 booking(s); it cannot be deleted"` |
| Plain-SQL second row for (show 7, seat 5) | `duplicate key value violates unique constraint "uq_booking_seats_show_seat"` |

Scratch copy also: duplicate ids → `400`; empty / 11 seats → `400`; seat 999 → `404`; seats of another screen → `400`; a show started 10 minutes ago (inserted with SQL) → `409`; show 99 / booking 99 → `404`; the race (18.2); plain-SQL mismatched show → composite FK error; plain-SQL `DELETE` of a show with bookings → `still referenced from table "bookings"`.

**Left over on your data:** show 7's CLASSIC price is 999 unless you set it back (bookings keep 280 either way).

### 18.8 Quiz answers (Stage 4E): 4 of 4

**Q1. Two people book the same seat at the same moment?** → "one gets the booking, one gets the error". ✅ In detail:
- The first to insert its seat row wins (`201`).
- The second insert **waits**: Postgres can't know yet whether the first transaction's key will really exist, so it blocks until that one commits or rolls back. Then it fails with the duplicate key → `409`.
- Left in the database: only the winner's booking; the loser's whole transaction rolled back (only an id gap).

**Q2. `UNIQUE (seat_id)` instead of `(show_id, seat_id)`?** → "a seat can be booked for many shows, so both columns are needed". ✅ With `seat_id` alone, A-1 could be sold once **ever**: Rahul's show-8 booking (a `201` above) would have been refused, and every future show on that screen.

**Q3. No stored price; the ticket reads the current price?** → "prices change, that breaks the records". ✅ Booking 1 would turn into 999 + 999 + 400 = 2398 while the customer paid 960: wrong refunds, totals that disagree with payments, sales reports that change after the fact.

**Q4. Cancelling: why does `UNIQUE (show_id, seat_id)` get in the way?** → "the old pair blocks a new row, so we need a status; updating the old row makes the data unreliable". ✅
- The cancelled row `(7, A-1)` still exists, so re-selling A-1 hits the unique key.
- Bad fix: reuse or update the old row → loses who had it and breaks refund records.
- Good fix: a status on each seat row + a **partial unique index**: `CREATE UNIQUE INDEX ... ON booking_seats (show_id, seat_id) WHERE status = 'ACTIVE'`. Uniqueness applies only to active rows; cancelled rows stay as history.
- The catch for Stage 7: the status lives on `bookings`, but a partial index sees only its own table, so `booking_seats` needs its own `status`, kept in step on cancel.

**New topics (Stage 4E):**
- [ ] Unique constraints as concurrency control; what a blocked insert waits for
- [ ] Denormalization + composite foreign keys
- [ ] Snapshots: store facts as they were (prices, times)
- [ ] `@OneToMany` `mappedBy`, owning side, `cascade`, `orphanRemoval`
- [ ] `Comparator.comparing(...).thenComparing(...)`; nested records
- [ ] Partial unique indexes; soft delete vs history

---

## 19. Next

1. ~~Stage 3: PostgreSQL, JPA, Flyway, `@Transactional`~~ ✅ (`998a7d7`, `da988ee`, `bf3b066`)
2. ~~Stage 4: theatres + screens, seats, prices per seat type, time zones, bookings~~ ✅ (`8977c0c`, `96775d7`, `c214954`, `0737e00`, `69a54e7`)
3. **Stage 5: concurrency.** A friendly message for the booking race (18.2); fix the show-clash race (13.8 Q4) and the seat-layout race (15.5); seat holds ("held for 10 minutes"); optimistic vs pessimistic locking; isolation levels in practice.
4. Later: Stage 6 users + login; Stage 7 payment + booking lifecycle, cancelling with a partial unique index (18.8 Q4); Stage 8 Testcontainers, pagination (16.6), a fixed `Clock` in tests (17.5); a tiebreaker for show sorting (17.8 Q3); a clearer error for bad enum values (15.6 Q3); DELETE for theatres and screens.
