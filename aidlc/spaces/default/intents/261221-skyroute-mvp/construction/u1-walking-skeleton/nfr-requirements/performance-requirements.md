# Performance Requirements - u1-walking-skeleton

Inputs: `construction/u1-walking-skeleton/functional-design/functional-spec.md` and `rules.md`, `inception/requirements-analysis/requirements.md` (NFR13, NFR16), `inception/contract-design/contract-summary.md` (C2 3 s budget), `nfr-requirements-questions.md` Q1.

| ID | Requirement | Target | How it is measured |
| --- | --- | --- | --- |
| NFR13.1 | Core infrastructure starts and reports healthy | Within 180 s of the start command, from a clean checkout with images already pulled | Stack start script timing (AC1.1.1, BR1.1) |
| NFR13.2 | The app profile (gateway, search stub, adapter, WireMock stand-in, frontend) starts and reports healthy | Within 5 minutes of the start command on the 16 GB laptop (Q1) | Stack start script timing |
| NFR16.1 | Stub search latency at the gateway | p95 under 1 s over 100 sequential calls on the warm stack, first call excluded (Q1) | Local script against `POST /api/v1/searches`, not in CI |
| NFR16.2 | Adapter budget | The search stub stops waiting for the adapter at 3 s and answers 503 (C2, BR3.4) | Integration test with a WireMock fixed delay above 3 s |

## Resource constraints

- Each Spring Boot container has a maximum heap of 384 MB (NFR16, BR1.3); the gateway, search stub and adapter use it.
- Jaeger's container is limited to 512 MB of memory (see `observability-requirements.md`).

## Notes

- No throughput target in phase 0: the skeleton serves one user on a laptop.
- The 1 s target is local and informative; the hard limit enforced by tests is the 3 s adapter budget.
