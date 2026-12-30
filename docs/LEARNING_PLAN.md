# Learning plan: the [Topic: ...] tags from BUILD_NOTES.md

About 95 topics from [BUILD_NOTES.md](BUILD_NOTES.md), grouped into 20 lessons.
Each lesson covers the topic in general first, then where it shows up in BMS.
Mark a lesson ✅ when done.

| # | Lesson | Topics | Status |
|---|---|---|---|
| 1 | Java toolchain | JDK/JRE/JVM, Maven lifecycle (compile, test, package), dependency management and transitive dependencies | ✅ |
| 2 | Spring core | IoC / dependency injection, bean scopes (singleton, prototype, request), constructor vs field injection | ✅ |
| 3 | Life of a web request | HTTP request/response anatomy, servlet container / Tomcat thread pool, DispatcherServlet and HandlerMapping, JSON with Jackson | ✅ |
| 4 | Architecture | layered architecture, separation of concerns, DTO vs entity, mass assignment / over-posting, parameter object | ✅ |
| 5 | Modern Java I | records, immutability, Optional, lambdas and functional interfaces, method references | in progress |
| 6 | Modern Java II | inheritance and polymorphism, checked vs unchecked exceptions, @ControllerAdvice, Integer/Long cache and `==` vs `equals` | |
| 7 | Collections | HashMap vs LinkedHashMap vs TreeMap, ConcurrentHashMap vs HashMap vs synchronized | |
| 8 | Concurrency basics | race conditions, check-then-act, thread safety, atomic operations / CAS | |
| 9 | REST & HTTP | REST resource design, status codes 2xx/4xx/5xx, PUT vs PATCH, idempotency and idempotency keys, headers (Location, Content-Type), keep-alive, connection refused vs timeout vs 5xx | |
| 10 | Money & time | floating point vs BigDecimal, RoundingMode (HALF_UP vs HALF_EVEN), java.time, storing time in UTC | |
| 11 | Dev environment & security | git config levels (system/global/local/includeIf), SSH public-key auth, Docker (containers, images, volumes, ports), network interfaces / loopback / least exposure, 12-factor config and secrets | |
| 12 | DB access basics | ORM, JPA vs Hibernate, connection pooling / HikariCP, prepared statements and SQL injection, information leakage in error messages | |
| 13 | Migrations & ops | database migrations, Flyway, schema drift, expand and contract, transactional DDL (Postgres vs MySQL), zero-downtime migrations, Postgres lock levels, CREATE INDEX CONCURRENTLY, pg_dump / pg_restore, backups, point-in-time recovery | |
| 14 | Indexes | B-tree, composite indexes, leftmost prefix, EXPLAIN / EXPLAIN ANALYZE, query planner, expression indexes, unique constraints vs unique indexes, exclusion constraints / range types | |
| 15 | JPA queries | N+1 problem, JOIN FETCH, @EntityGraph, Spring Data derived queries, JPQL, @Query | |
| 16 | JPA internals | entity states, persistence context, dirty checking, flush, merge, first- vs second-level cache | |
| 17 | Transactions | ACID, WAL, @Transactional, transaction propagation, Spring AOP proxies and self-invocation | |
| 18 | Isolation | isolation levels (READ COMMITTED, REPEATABLE READ, SERIALIZABLE), lost updates, write skew, MVCC and VACUUM | |
| 19 | JPA mapping & performance | enum mapping STRING vs ORDINAL, AttributeConverter, IDENTITY vs SEQUENCE, JDBC batching, Hibernate pooled optimizer, reWriteBatchedInserts | |
| 20 | Odds & ends | derived data / denormalization, Spring AOT, GraalVM native images | |

New `[Topic: ...]` tags added to BUILD_NOTES.md in later stages go into the matching lesson, or a new row.

Visual notes (diagrams for each lesson): [learning-visuals.html](learning-visuals.html), also kept as a private artifact: https://claude.ai/artifact/9BBrfRS892nZdcJQpWWwnz
