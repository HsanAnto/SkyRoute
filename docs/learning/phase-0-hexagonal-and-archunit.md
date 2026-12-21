# Phase 0 - Hexagonal layout and ArchUnit

## What it is

The hexagonal architecture (ports and adapters) keeps business rules in the middle of a service and pushes every technology to the edge:

- `domain`: entities, value objects and rules, written in plain Java with no framework type.
- `application`: use cases and the *ports* (Java interfaces) they need from the outside world.
- `adapters`: the technology. `adapters/in/web` turns HTTP into use-case calls; `adapters/out/http` implements ports by calling other services.
- `config`: Spring wiring and typed configuration.

ArchUnit is a Java library that reads the compiled classes and fails a unit test when a dependency rule is broken.

## Why SkyRoute uses it

The project replaces stubs with real services phase after phase (the skeleton's `search-service` becomes the real fan-out in phase 1). Keeping the rules framework-free means the domain tests stay fast and the adapters can change without touching them. The rule is mandated by the team Code Style practice and by BR1.5.

## How it is implemented here

Every backend service uses the packages `com.skyroute.<service>.{domain,application,adapters,config}` (`docs/09-conventions.md`). In phase 0:

| Service | Domain | Application | Adapters |
| --- | --- | --- | --- |
| `api-gateway` | `CorrelationId` | none | correlation filter, CORS, error handler |
| `search-service` | `StubSearchResult`, `StubOffer`, `Money`, `ProviderStatus`, `Slice`, `Segment` | `SearchUseCase`, port `ProviderSearchPort` | `SearchController`, `IgnavProviderClient` |
| `provider-ignav` | `IgnavOfferMapper` and its value types | `ProviderSearchUseCase`, port `IgnavSearchPort` | `ProviderSearchController`, `IgnavClient` |

Use cases are plain classes created by a `@Configuration` class, so `application` needs no Spring annotation either.

## How it is tested

Each service has `HexagonalArchitectureTest` with two rules:

1. Classes in `..domain..` depend only on `java..` and on the domain package itself (no Spring, no Jackson, no adapters).
2. Classes in `..application..` do not depend on `..adapters..` or on Spring.

JaCoCo enforces 80% line coverage of `domain` and 70% of the service in `mvnw verify` (BR4.3).

## Spike

The spike checks, on a throwaway `spike/phase-0-hexagonal-archunit` branch that is never merged, that an ArchUnit rule written with `noClasses().that().resideInAPackage("..domain..")` fails the build when a domain class imports `org.springframework`, and that the JaCoCo `check` goal can hold a separate rule for one package.

### Outcome (run 2026-12-21)

Run in `search-service` with a throwaway class, deleted afterwards (the service builds green again).

1. Holds. A class in `com.skyroute.search.domain` calling `org.springframework.util.Assert` made `HexagonalArchitectureTest.domainDependsOnlyOnJavaAndItself` fail with "Rule 'classes that reside in a package '..domain..' should only depend on classes that reside in any package ['java..', '..domain..']' was violated", naming the method and line.
2. Holds. With the Spring import removed but 40 uncovered domain lines added, `mvnw verify` failed only on the package rule: "Rule violated for package com.skyroute.search.domain: lines covered ratio is 0.54, but expected minimum is 0.80"; the service-wide 70% rule still passed.

Still open from the code review: the application-layer rule passes only through `allowEmptyShould`, and there is no rule between `adapters.in` and `adapters.out` or towards `config`. These are tightened when phase 1 adds real application code.
