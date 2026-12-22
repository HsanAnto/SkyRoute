# Infrastructure Design - u2-search-service - Questions

Inputs read: `construction/u2-search-service/nfr-design/` (all designs and the review), `inception/domain-design/components.md`, `construction/u2-search-service/functional-design/functional-spec.md`, `inception/contract-design/contract-summary.md`, `infra/docker-compose/docker-compose.yml`, `scripts/verify.sh`, `.github/workflows/`, `docs/08-infrastructure.md`.

Already settled and not asked again: local only on Docker Compose; no cloud resource; the existing CI workflows and gates; Redis with one save per second on the `redis-data` volume, 80 MB of data and `volatile-ttl`; no published ports for the service or Redis; no alerts and no new dashboard; rollback by reverting the squash commit.

## Q1. [Architect] The findings on the quality design

The review found the design sound and left 2 major and 5 minor corrections. None changes a decision you made; they make the design do what was agreed:
- Major: a stopped adapter container usually fails by name lookup or connection timeout, not by a refused connection, so it would wrongly count as a failed call.
- Major: the Redis steps would appear in the traces without the correlation ID.
- Minor: a limit for connecting to Redis; stopping the Redis client from sending a counter change twice after a reconnection; three details of the counter scripts; the waiting time for a gateway connection; and the stack check, which would now get a stored answer where it expects an error.

A. Correct all seven now
B. Correct all seven now, and from here on correct review findings of this Unit without asking, as long as they change no decision of yours; each correction is listed for you at the next question or checkpoint
C. Leave the design as it is and carry them into the code plan
X. Other (please specify)

[Answer]: B. Correct all seven now, and from here on correct review findings of this Unit without asking, as long as they change no decision of yours; each correction is listed for you at the next question or checkpoint

## Ambiguity check

- A finding that would change an earlier answer, a requirement or the scope is still asked.
- Exchange rates: no document gives the values. They are fixed and approximate by design, so round values are proposed in the summary for confirmation.

## Consolidated Summary Confirmation

- Redis container: append-only file saved every second on the new `redis-data` volume, 80 MB of data, `volatile-ttl`, same 128 MB limit, still not published to the host.
- search-service container: gets the Redis address and the mounted rate file; starts after Redis has started and the adapter is healthy; same 512 MB limit. The memory total of the stack does not change.
- Exchange rates in `infra/config/exchange-rates.yaml`: 1 USD = 0.90 EUR = 4000 COP, with the date they were set. You can change them there at any time.
- Gateway: 50 connections to the service; a request waits at most 500 ms for a free one, then gets `503 /problems/service-unavailable`.
- Stack check (`scripts/verify.sh`): airports answer; a repeated search says it came from the cache; a counter survives a Redis restart; the adapter-down step uses a different search so it still gets the expected `503`.
- CI: same workflows and gates; the search workflow also runs when the rate file changes. No new secret.
- Monitoring: the U2 measurements in Prometheus; no new dashboard and no alerts.
- Corrections to the quality design (Q1): "never sent" also covers name lookup failure and connection timeout; Redis traces carry the correlation ID; Redis connection limit 200 ms; no command is sent twice after a reconnection; the counter scripts receive every field name they need, and an unreadable success answer keeps its count.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct
