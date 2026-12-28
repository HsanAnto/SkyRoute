# Reliability Requirements - u7-multi-provider-search

Inputs: `construction/u7-multi-provider-search/functional-design/functional-spec.md` (WF1 to WF4, States) and `rules.md` (groups 1, 2, 3, 6 and 8), `inception/requirements-analysis/requirements.md` (NFR4, NFR12, NFR13), `inception/contract-design/contract-summary.md` (C1, C2), ADR 0007, `nfr-requirements-questions.md` Q1.

There is no availability target: the stack runs on demand on a laptop. The requirement is that the failure of one site is never the failure of the search.

## One site fails

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR4.1 | For each of the three sites in turn, a refused connection, a lost connection, a `500`, an answer that cannot be read, an answer over 2 MB and no answer at all give `200 PARTIAL` with the offers of the other two | Integration tests, each fault for each site |
| NFR4.2 | A fast failure is retried once, after a wait of 200 ms, inside the site's limit and only while its circuit is closed; a timeout is never retried | Integration tests: fails once and then works; fails twice; fails after 2.1 s |
| NFR4.3 | The circuit of a site opens when 5 of its last 10 calls failed. While it is open no call reaches the site, and it is tried again after 30 s by one search only | Unit tests with a clock under control; integration test with 20 searches at the end of the wait: exactly one call |
| NFR4.4 | A circuit never stays in its trial state by itself, whatever way the trial ends | Unit test for every end listed in BR2.3 |
| NFR4.5 | An unexpected error in the part of one site does not change the parts of the others | Integration test with an error raised in one part |
| NFR4.6 | With Redis down, a search answers `200 PARTIAL` with SkyRoute Air's offers, and no call reaches Ignav or SerpApi. It works again within 10 s of Redis coming back | Integration test with Redis stopped and started |
| NFR4.7 | When no site answers, the search answers `503 /problems/no-provider-available` | Integration test: a mix of timeout, error and open circuit |
| NFR4.8 | A failure in the gateway's measurement never changes or delays the answer | Gateway test with a header that is missing, repeated or wrong |

## Keeping the allowance right

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR17.1 | A retry reserves and settles its own call. With one call left, the first call uses it and there is no retry | Testcontainers test |
| NFR17.2 | Two reservations of one search are each settled exactly once, also when the search is cancelled between them | Testcontainers test that reads the counters |
| NFR17.3 | The calls already used count in the 90% cut-off without being written to Redis: with 1,000 in total, 898 counted and 2 already used, no call is made | Testcontainers test |
| NFR17.4 | An open circuit uses no reservation | Testcontainers test |

## Start, stop and documents

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR13.1 | The stack with the new stand-ins starts with `docker compose up` and is healthy within the 5 minutes agreed for the `apps` profile | `verify.sh` |
| NFR13.2 | A wrong setting (calls already used, weights, circuit, address of an active site) stops the start with a message that names it | Start-up tests |
| NFR13.3 | Health stays `UP` while sites or Redis are down | Integration test |
| NFR13.4 | On shutdown running searches get 14 s to end, more than the longest search, so that reservations are settled | Integration test |
| NFR13.5 | The READMEs of both services, of Compose and of the load test cover BR10.2 | Pull request review |

## Quality gates

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR12.1 | At least 80% line coverage of the domain layer and 70% of each service | JaCoCo in CI |
| NFR12.2 | Grouping, tags, order, status, circuit and allowance are written test-first; measurements and stand-ins test-after | Code plan and review |
| NFR12.3 | Answers are validated against C1, and the calls to sites and the answers of the stand-ins against C2 | Contract tests |
| NFR12.4 | No blocking static-analysis issue; formatting clean; hexagonal rules hold | SonarCloud, Spotless and ArchUnit in CI |
| NFR12.5 | The order of an answer is the same whichever site answers first | Unit test over every arrival order of the three sites |

## Rollback

The pull requests can be reverted from the newest to the oldest, and each version on the way works. Nothing changes in the form of the stored results or counters. SerpApi and SkyRoute Air can also be switched off by a setting, which gives back the search of phase 1 with Ignav only.
