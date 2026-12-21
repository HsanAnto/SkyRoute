# ADR 0005 - Tech stack

**Status:** Accepted
**Date:** 2026-12-20

## Decision
- Java 25 (LTS) and Spring Boot 4 for every backend service, with Spring Cloud Gateway, Resilience4j, Spring Data JPA, Flyway and Spring Cloud AWS.
- Angular (latest stable) with Angular Material for the frontend.
- PostgreSQL and Redis.
- Maven as the build tool, through the Maven Wrapper in each service.

Exact versions, including compatibility between Spring Boot, Spring Cloud and Spring Cloud AWS, are pinned when the first service is scaffolded, based on the stable releases available at that time.

## Consequences
- Positive: a modern stack that is in high demand for Java backend roles.
- Positive: Java virtual threads simplify parallel calls to providers.
- Negative: some libraries may lag behind the latest Spring Boot release. If that happens, the project uses the previous compatible version and records it in a new ADR.
