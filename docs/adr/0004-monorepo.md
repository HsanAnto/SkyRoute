# ADR 0004 - Monorepo

**Status:** Accepted
**Date:** 2026-12-20

## Context
A single developer maintains around eleven services and a frontend. One repository per service would multiply configuration and complicate changes that span contracts.

## Decision
Use a single repository with `services/`, `providers/`, `frontend/`, `contracts/` and `infra/`. Each service builds independently, and CI workflows are triggered by path.

## Consequences
- Positive: a contract change and its implementations ship in the same pull request.
- Positive: a single place to present the project.
- Negative: services must not share domain code; they share only contracts (OpenAPI and JSON Schema).
- Negative: technical code that two services need is copied. `RenewableHttpClient.java` is a deliberate copy in `search-service` and `provider-ignav`: a fix must be made in both files. `scripts/check-client-copies.sh`, run by `verify.sh` and CI, fails when they differ, and SonarCloud's check for copied code skips the copy in `provider-ignav`. (Added 2026-12-28)
