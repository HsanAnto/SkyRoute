# Phase 1 - WireMock answers from a specification

## What it is

WireMock is an HTTP server that gives prepared answers (*stubs*). A stub is only useful if the real service would answer the same way. An *OpenAPI specification* describes the requests and answers of an API, so a stub can be checked against it by a program.

## Why SkyRoute uses it

Automated tests never call a provider, and every real Ignav call uses the free allowance. Development, tests and CI therefore run against a stand-in. If the stand-in had an invented format, everything would pass and the first real call would fail.

## How it is implemented here

- The stubs are in `infra/docker-compose/wiremock/ignav/`. Compose mounts that folder, and the adapter's tests load the same files, so the two cannot differ.
- `src/test/resources/ignav/ignav-openapi-trimmed.yaml` is a copy of Ignav's public specification with only the three operations we use, its source and its date.
- The test `StandInAnswersTest` asks every stub for its answer and validates it against that copy. `IgnavClientTest` validates what we send in the same way.
- Errors, delays and broken bodies are added by each test in code.
- In Compose, WireMock keeps no journal of the requests, keeps only the start of each answer for its log, and Java has a fixed heap of 288 MB.

## How it is tested

By the two tests above. The specification is a copy: when Ignav changes its API, the copy must be renewed by hand.

## Spike

The spike asks whether one set of files can serve Compose and the tests and be validated, and whether WireMock can serve 20 answers of 5 MB in its 256 MB.

### Outcome (run 2026-12-22)

`wiremock/wiremock:3.13.3` and the test library of the same version, json-schema-validator 3.0.9.

The same folder gave the same answer in the container and in the Java library: 230 itineraries, written by a template of 30 lines.

| Checked against the specification | Result |
| --- | --- |
| The answer of the stub | Valid |
| The token under another name | Refused |
| The price as text | Refused |
| `aircraft` missing, which may be `null` but not absent | Refused |
| A request with a field Ignav does not know | Refused |

Three rounds of 20 requests at once for an answer of 5.2 MB:

| Memory | Settings | Answered with `200` |
| --- | --- | --- |
| 256 MB | As before this Unit | 4, 4, 3 |
| 256 MB | No journal, 75% for Java | 11, 13, 9 |
| 256 MB | The same, and at most 1 KB of each answer kept for the log | 19, 20, 20, using all of its memory |
| 384 MB | No journal, 75% for Java | 19, 20, 20 |
| 384 MB | The same, and at most 1 KB of each answer kept for the log | 20, 20, 20, using 273 MB |

256 MB is not enough. The infrastructure design foresaw it and allows 384 MB, so the stand-in gets the settings of the last row. The surprise was the log: WireMock copies each answer for it even without a journal, and `--logged-response-body-size-limit` stops that.

In phase 2 the stand-in ran for hours on the normal stack, filled its 384 MB and swapped. It now has 512 MB and a fixed heap of 288 MB, which is what 75% of 384 MB was. With a share of the container, a higher limit would also have meant a larger heap.
