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
- Negative: technical code that two services need is copied, and a fix must be made in both files. `RenewableHttpClient.java` and `AnswerStream.java` are deliberate copies in `search-service` and `provider-ignav`. `scripts/copied-files.txt` lists every such pair; `scripts/check-copied-files.sh`, run by `verify.sh` and CI, fails when two files of a pair differ, or when SonarCloud's check for copied code skips any file that is not a copy in that list. (Added 2026-12-28)
