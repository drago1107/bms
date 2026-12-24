# BMS build notes: what we built, step by step, and why

A BookMyShow-style backend in Java + Spring Boot, built to learn backend engineering.
This file covers everything up to **Stage 2A (done 21 Dec 2026)**. Each step says **what**, **why**, **how** and the **tradeoffs**, with links to the code.
Words in **[Topic: ...]** are things worth learning separately.

---

## 0. The plan (where we are)

| Stage | What | Status |
|---|---|---|
| 1 | Project skeleton + `GET /health` | ✅ |
| 2A | Movies CRUD with layers (in memory) | ✅ |
| 2B | Request validation, then Shows API | ⏭️ next |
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

## 8. Next: Stage 2B

1. **Validation:**
   - `spring-boot-starter-validation`, with `@NotBlank` / `@Positive` on `MovieRequest` and `@Valid` in the controller.
   - A handler that returns `400` listing **each bad field**.
   - `int durationMinutes` → `Integer`, so "missing" and "zero" can be told apart with a clear message.
2. **Shows API:** a Show belongs to a Movie, so this is the first relationship between two resources. We'll decide the URL shape (`/movies/{id}/shows` vs `/shows?movieId=`) and how to store time (`LocalDateTime` vs `Instant`).
