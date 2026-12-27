# BMS build notes: what we built, step by step, and why

A BookMyShow-style backend in Java + Spring Boot, built to learn backend engineering.
This file covers everything up to **Stage 2B part 2: Shows API and its business rules (27 Dec 2026)**. Each step says **what**, **why**, **how** and the **tradeoffs**, with links to the code.
Words in **[Topic: ...]** are things worth learning separately.

---

## 0. The plan (where we are)

| Stage | What | Status |
|---|---|---|
| 1 | Project skeleton + `GET /health` | ✅ |
| 2A | Movies CRUD with layers (in memory) | ✅ |
| 2B | Request validation ✅, Shows API ✅, business rules (409s) ✅ | ✅ |
| 3 | PostgreSQL + JPA (swap only the repository) | |
| 4 | Full domain: Theatre, Screen, Show, Seat, Booking; streams | |
| 5 | Seat booking: transactions, concurrency, locking | |
| 6 | Users + login: Spring Security + JWT | |
| 7 | Mock payment + booking lifecycle | |
| 8 | Pagination, Redis cache, tests, OpenAPI, Docker | |
| 9 | AI booking assistant (Spring AI, tool calls) | |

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

### 3.4 The repository: [MovieRepository](../src/main/java/com/lakshya/bms/repository/MovieRepository.java) + [InMemoryMovieRepository](../src/main/java/com/lakshya/bms/repository/InMemoryMovieRepository.java)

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
- [ShowRepository](../src/main/java/com/lakshya/bms/repository/ShowRepository.java) + [InMemoryShowRepository](../src/main/java/com/lakshya/bms/repository/InMemoryShowRepository.java): `findByMovieId` checks every show (an index fixes this in Stage 3).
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

## 11. Next

1. ~~Paste the 20 min buffer, check the delete block, commit step B~~ ✅ done (`9fb996c`, both 409s checked on your app after a restart).
2. ~~Fix Q3: changing a movie's length must not create clashing shows~~ ✅ done (10.6).
3. Then **Stage 3: PostgreSQL + JPA**: swap the in-memory repositories for real tables; foreign keys, indexes, `ORDER BY` replace code we wrote by hand.
