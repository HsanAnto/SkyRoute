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
