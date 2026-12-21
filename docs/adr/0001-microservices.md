# ADR 0001 - Microservices architecture

**Status:** Accepted
**Date:** 2026-12-20

## Context
The project aims to demonstrate distributed-systems skills. A modular monolith would be faster to build, but it would not exercise service-to-service communication, partial failures, eventual consistency or independent deployment.

## Decision
Build SkyRoute as microservices, each with its own database, communicating through REST (synchronous) and events (asynchronous), behind an API gateway.

## Consequences
- Positive: enables resilience patterns, sagas, the transactional outbox, distributed tracing and independent deployment.
- Positive: each provider is an isolated adapter; adding one does not affect the others.
- Negative: more infrastructure and higher cloud cost. Mitigated with Docker Compose for local development and an AWS environment that can be stopped.
- Negative: more complex testing. Mitigated with Testcontainers, WireMock and contract tests.
