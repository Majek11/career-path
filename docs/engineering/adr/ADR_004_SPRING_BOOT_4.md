# ADR 004 · Spring Boot 4 migration

Accepted 2026-12-17 for private-beta stabilization.

## Decision

Move the modular monolith to Spring Boot 4.2.0 and its managed dependency set while retaining Java 21. Use Boot's MVC, Flyway and test starters, Spring Framework 7.1.x, Spring Security 7.2.x, Jackson 3, Tomcat 11 and Testcontainers 2 through dependency management. Do not set independent versions for Spring, Jackson, Tomcat, PostgreSQL JDBC or Flyway.

The migration replaces Boot 3's web and Flyway starter coordinates with `spring-boot-starter-webmvc` and `spring-boot-starter-flyway`; Jackson imports use `tools.jackson`. Testcontainers uses its PostgreSQL module. Contracts, routes and database migrations remain unchanged by the framework move.

## Rationale and evidence

Spring's Boot 4 migration guidance describes the Framework 7 and Servlet 6.1 baseline, modular starters and Jackson 3 migration. The current Boot requirements support Java 21. See [Boot migration guide](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide) and [system requirements](https://docs.spring.io/spring-boot/system-requirements.html). Maven resolution and compilation verified the managed artifacts available on 2026-12-17; full runtime CVE review is recorded in Sprint 04.

Boot 4's Jackson 3 defaults differ for omitted primitive booleans and checked parsing exceptions. Configuration and parser updates preserve existing API semantics; regression tests cover these paths. Authentication session fixation behavior also differed in the test environment, so the login success handler explicitly rotates an existing session ID. Backend tests verify rotation and logout invalidation.

## Risks and rollback

Boot 4 and Framework 7 are a major-version change. Re-run API, database, browser and container checks on every supported deployment target. Jackson 3 can differ from Jackson 2 for coercion, unknown values and constraints. Keep strict request validation and fixture parsing tests. Do not rely on unexecuted Linux/Compose evidence.

Rollback is a source-control revert of this POM/source change set to the last Boot 3.5 checkpoint. No database migration is required solely for the framework change. V8–V10 migrations are independent and must not be rolled back by reverting the framework; use forward database migrations and the documented encrypted backup/recovery procedure.
