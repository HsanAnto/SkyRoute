# Phase 2 - Load test with k6

## What it is

A *load test* sends many requests at once and measures how long the answers take. k6 runs a script in JavaScript with a number of *virtual users*, who each repeat the same steps. A *threshold* is a target on a measurement; when one is missed, k6 ends with an error.

The *p95* is the time that 95% of the requests stay under.

## Why SkyRoute uses it

The targets say p95 under 5 s for a new one-way search, 10 s for a round trip and 300 ms for a stored one, with 10 travelers at once and also while one site fails. A test with one search at a time cannot show that. Phase 1 also saw 14 of 20 searches at once fail in 1 of 23 rounds, which only many rounds can find again.

## How it is implemented here

- `scripts/load-test.sh` starts k6 in a container on a stack of its own, with stand-ins for every site. No real site is called.
- One script holds all the steps. Each step is a run of its own, so a missed target does not hide the next one.
- Every answer is checked: a fast answer that skipped a site must not help a target. The rate of good answers must be 100%.
- Each step also has a target for its number of searches, because a run that is cut short passes the other targets.
- A search that fails is printed with its correlation ID, which finds it in the logs of the services.
- k6 writes its result as one line of JSON to its standard output, and messages to the error output. The container needs no folder to write to.
- Usage reports of k6 to its maker are switched off.

## How it is tested

`scripts/test-load-test.sh` replaces `docker` and checks the safety steps: the normal stack running, real calls on, a key present, too little allowance, and cleaning up after an error or an interruption. The complete run is the test of the rest.

## Spike

The spike asks whether one script can keep 10 travelers and 20 at once, check each answer, name the search that failed and end with an error when a target is missed; whether the chosen version runs on Docker for Windows without special rights; and how much memory k6 and the stand-ins need.

### Outcome (run 2026-12-28)

`grafana/k6:2.4.0` and `wiremock/wiremock:3.13.3` on Docker for Windows, in a network without a way out.

| Question | Result |
| --- | --- |
| 10 travelers, 60 searches of 3.6 s | 22 s, p95 of 3,628 ms, end code 0 |
| Target set to 3 s | Named in the error output, end code 99 |
| One wrong answer among 20 | Its number, correlation ID and the site that failed are printed, end code 99 |
| Rights | Runs as the user of the image, without any capability and with a read-only file system |
| Switch of a stand-in | A WireMock scenario set through its administration address works. The first state must be called `Started`; WireMock refuses a name that no answer uses |

Three things would have made the test pass for the wrong reason:

- **20 at once were not 20.** `http.batch` sends at most 6 requests at once to one address. A round took 14.4 s while each search still showed 3.6 s. With `batchPerHost: 20` a round takes 3.6 s. The script measures the round too.
- **A run cut short passes.** With 60 searches ordered and time for none, k6 ended with code 0, because a target without values is not missed. A target for the number of searches gives code 99.
- **An interruption has its own code**, 105, when k6 is the first program of the container. A shell around it hides the signal, and all 60 searches still ran.

Memory, with 20 searches at once:

| Container | Limit | Highest |
| --- | --- | --- |
| Stand-ins, 50 offers in each answer, 300 searches | 384 MB | 114 to 135 MB |
| Stand-ins, answers of almost 2 MB, 100 searches | 384 MB | 346 to 367 MB, none ended for lack of memory |
| k6, answers of 130 cards | 256 MB | 44 MB |
| k6, 20 answers of 2 MB, read whole | 256 MB | 201 MB |
| k6, 20 answers of 6 MB, read whole or only as text | 256 MB | Ended for lack of memory |
| k6, 20 answers of 6 MB, body not read | 256 MB | 23 MB |

So the largest step must not read answers of that size in k6. What each site gave is also in the log lines of `search-service`, where that step already reads the number of offers.

`memory.peak`, the usual file for the highest memory of a container, does not exist in the Linux of Docker for Windows used here (kernel 5.15). The older `memory.max_usage_in_bytes` does. The script has to know both, because newer systems have only the first. A run on a GitHub machine was not possible in the spike.
