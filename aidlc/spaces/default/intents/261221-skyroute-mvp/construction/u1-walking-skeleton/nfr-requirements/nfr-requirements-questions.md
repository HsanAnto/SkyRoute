# NFR Requirements - u1-walking-skeleton - Questions

Inputs read: `construction/u1-walking-skeleton/functional-design/functional-spec.md` and `rules.md`, `inception/requirements-analysis/requirements.md` (NFR1 to NFR17), `inception/contract-design/contract-summary.md` (C1, C2, C8), team and project practices, `inception/delivery-planning/external-dependency-map.md`.

Already settled and not asked again:
- Applies to U1: NFR9 (no secrets), NFR10 (no critical vulnerabilities), NFR11 (end-to-end trace), NFR12 (coverage floors and static analysis), NFR13 (one-command start and README), NFR14 (keyboard and contrast on S0), NFR15 (no personal data in logs and traces; the skeleton carries none), NFR16 (384 MB heap per service, 16 GB machine), NFR17 (zero spend).
- Not for U1: NFR1 to NFR8 (multi-provider search, cache, seat holds, events, idempotency, JWT), which belong to later Units.
- Provider budget 3 s (C2); core stack healthy within 3 minutes (AC1.1.1); CI runs without SonarCloud until its project is set up, noted in the pull request (external dependency map).

## Q1. [Architect] Speed targets for the skeleton

A. Stub search p95 under 1 s on the local stack (adapter budget 3 s is the upper bound), and the whole app profile healthy within 5 minutes of the start command on the 16 GB laptop
B. No speed target in phase 0; only the functional checks and the 3 s adapter budget
C. Stub search p95 under 500 ms, app profile healthy within 3 minutes
X. Other (please specify)

[Answer]: A. Stub search p95 under 1 s on the local stack (adapter budget 3 s is the upper bound), and the whole app profile healthy within 5 minutes of the start command on the 16 GB laptop

## Q2. [Architect] Trace sampling and keeping traces locally

A. Sample 100% of traces locally; Jaeger keeps traces in memory only, so they are lost when Jaeger restarts
B. Sample 100%; Jaeger keeps traces on a local volume so they survive restarts (bounded to 7 days)
C. Sample 10% to save memory; in memory only
X. Other (please specify)

[Answer]: X. 100%, in memory, with a cap on stored traces (for example 10,000) so Jaeger's memory stays bounded on the 16 GB machine.

## Ambiguity check

- Q2 "for example 10,000": taken as the cap, 10,000 traces in Jaeger's in-memory store; the oldest are dropped first. Jaeger's container memory is also capped (512 MB) so the cap and the 16 GB budget (NFR16) agree. Shown in the summary for confirmation.
- Q1: p95 measured over 100 stub searches from a script against the warm local stack (after the first call), not in CI.

## Consolidated Summary Confirmation

- Performance: stub search p95 under 1 s over 100 calls on the warm local stack; 3 s adapter budget as the hard upper bound; app profile healthy within 5 minutes; core stack within 3 minutes (Q1, AC1.1.1).
- Observability: 100% trace sampling; Jaeger in memory with at most 10,000 traces (oldest dropped first) and a 512 MB container memory cap; correlation ID and trace ID in every log line; health endpoint per service (Q2, NFR11).
- Security: no secrets in the repository, secret scan blocks merges (NFR9); gateway and Collector CORS limited to the frontend origin, allowing the `X-Correlation-Id` and `traceparent` request headers and exposing `X-Correlation-Id` in responses; malformed correlation IDs replaced and never logged; no critical findings in dependency and image scans (NFR10); no personal data in logs or traces (NFR15).
- Resources: 384 MB heap per Spring Boot container; whole phase stack fits the 16 GB laptop (NFR16); zero spend (NFR17).
- Quality: coverage floors 80% domain and 70% per service; no blocking static-analysis issue (NFR12); S0 keyboard-operable with AA contrast (NFR14).

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct
