# Load test of the search

Proves with [k6](https://k6.io) that a search over three sites keeps its time targets with 10 travelers at once, also while SkyRoute Air fails, and that 20 searches at once neither fail nor fill the memory. It never calls a real site: stand-ins answer for all three.

## Run it

From the repository root, in Git Bash or on Linux:

```bash
# 1. Stop your stack: both use the same ports. Your data stays.
docker compose -f infra/docker-compose/docker-compose.yml --profile apps --profile observability stop

# 2. Run one of the two.
bash scripts/load-test.sh complete   # every step, about 15 minutes plus building and starting
bash scripts/load-test.sh short      # the steps of a pull request, about 3 minutes plus building and starting

# 3. Start your stack again, with the images just built.
docker compose -f infra/docker-compose/docker-compose.yml --profile apps --profile observability up -d
```

Run `complete` before merging a change to the search, to a site or to their limits. `e2e.yml` runs `short` on pull requests, after the browser tests.

The script builds the images from the current code, starts a stack of its own and removes it at the end, also after an error and after Ctrl+C. Its Compose project, network and data are called `skyroute-load`, and its settings are in `load.settings`. It does not read `infra/docker-compose/.env` and removes from its own environment every variable that the Compose file reads, so neither a key nor another value of your shell reaches the test. On GitHub `short` uses the stack of the job instead.

It stops before the first search when

- your stack is running (it says how to stop it and never stops it itself);
- real Ignav calls are on, or it cannot tell;
- the Ignav adapter is not running or has a key, or SerpApi's address is not that of its stand-in;
- Ignav or SerpApi has room for fewer than 20 calls at one of its limits. It never clears a counter.

`bash scripts/test-load-test.sh` tests these rules and those about memory with an invented Docker, in about 5 minutes on Windows and without any container.

## Steps

Each step is one run of k6 with its own targets. After a step that fails, the next one still runs and the script ends with an error.

| Step | `short` | `complete` | Target |
| --- | --- | --- | --- |
| Warm-up, not counted | yes | yes | Every site `OK` within 60 s |
| New, one way | - | 200 | p95 under 5 s; own work p95 under 200 ms |
| New, round trip | - | 200 | p95 under 10 s; own work p95 under 200 ms |
| Stored | 200 | 500 | p95 under 300 ms, with SkyRoute Air asked live |
| Live details of a SkyRoute Air offer | - | 100 | p95 under 300 ms |
| New, SkyRoute Air failing | 100 and 100 | 200 and 200 | As above, one way and round trip |
| Recovery of SkyRoute Air, not counted | yes | yes | `OK` within 60 s |
| 20 at once | 1 time | 70 times | Every answer good; Ignav at most 1 s over its simulated 3.6 s |
| Largest stored answer | - | 20 | None; it says whether the p95 is under 1 s |
| Largest load on memory | - | 20 at once | 200 new offers from each site; the memory rules below |

- The targets are requirements (`docs/06-non-functional-requirements.md`). They are never lowered to make a run pass.
- New and stored searches come from 10 travelers at the same time.
- *Own work* is the time of the whole request without the slowest site: grouping, storing, the gateway and the network.
- Every search is checked too, so that a fast answer that skipped work cannot help a target: 200, Ignav and SerpApi `OK` and new (or from store in the stored step), SkyRoute Air `OK` and never from store (or failing in that step), offers, and at least one flight sold by both Ignav and SerpApi. One search that breaks a rule fails the step.
- Each step also needs its exact number of searches, because k6 does not count a target without values as missed.
- The answers of the last step are too large for the memory of k6. It checks only the status, and the script reads in the log of `search-service` what each site gave to each of the 20 searches.

## Memory

After every step the script reads the memory of the gateway, `search-service`, the Ignav adapter and the stand-ins. The run fails when one of the three services

- had part of its memory on disk (swap), now or earlier;
- was at the limit of its container because of its own memory;
- uses 384 MB of heap or more;
- started again or ended for lack of memory, or cannot be measured.

Only "did not end for lack of memory" would prove little: Compose sets no limit for swap, so Docker lets a container move as much again to disk before it ends it.

Being at the limit is not a fault in itself, so the script tells two kinds of memory apart:

- **Copies of files** (file cache). Linux fills free room with them and takes them back when a program needs it. The run only mentions this.
- **Own memory** (anonymous memory): heap, threads, classes, buffers. It cannot be taken back. When it no longer fits, it goes to disk or the container ends.

A hit of the limit counts as caused by own memory when memory went to disk, or when the process held 90% of the limit or more. The failure says which of these it was:

| Message | Meaning |
| --- | --- |
| `needs more memory than its ...` | Own memory did not fit. A real finding |
| `filled its ... with its own memory` | It just fitted, with nothing to spare. A real finding |
| `although it needs only ...` | Copies of files filled the container and pushed idle memory out |
| `without ever being at its limit` | The computer was short of memory. Close other programs and run again |

Two details. Older systems, Docker Desktop with cgroup version 1 among them, keep only the highest sum of memory and swap, so earlier swap is seen there when that sum passed the limit by more than 16 MB. And *own memory at most* is the highest value of the process, which also counts shared program files, so it can be a little above the highest memory of the container.

`memory.csv` also has the heap in use and reserved, the memory reserved outside the heap that the JVM names, direct buffers and threads. What is left between their sum and the own memory is held by the C library and the JVM itself.

## Stand-ins

Every departure from Buenos Aires (`EZE`) gets the answers of this test, whatever the destination and date: 50 offers from each site. Ignav answers after 3.6 s one way and 7.6 s round trip, SerpApi after 1 to 2 s, SkyRoute Air after 100 ms. 20 flights are sold by both Ignav and SerpApi. No other check leaves from there, and a running number gives each search its destination and date, so none repeats.

The answers are the files with `load` in their name in `infra/docker-compose/wiremock/`. They are templates that WireMock fills in, always with the same flights. `StandInFilesTest` (search-service) and `StandInAnswersTest` (provider-ignav) check them. The large answers of the last two steps are made by `large-answers.pl` and added to the running stand-ins.

## Results

In `tests/load/results/<time>-<complete or short>/`, which Git ignores. On GitHub the summary is on the page of the run, and the files are kept 30 days.

| File | What it holds |
| --- | --- |
| `summary.md` | The tables: what k6 measured, what the gateway measured in the same steps, the most memory of each container. For the pull request |
| `memory.csv` | One line for each container after each step: every measurement of its memory, in KB |
| `searches.csv` | One line for each search: times, statuses and correlation ID. No address and no answer |
| `failed.csv` | The searches that broke a rule, with the reason |
| `failed-step-<n>.txt` | For a step with such searches: their log lines in the gateway, `search-service`, the adapter and the stand-ins, and from their traces the times of each part |

k6 ends with 99 when a target is missed or an answer is wrong, and with 107 when a search that the step needs before it starts is not good.

### Complete run of 2026-12-29 (UTC)

All sites simulated, Docker Desktop on Windows 11 with 20 processors, code of phase 2 before U5 and U6. Every step passed, and no search failed.

**These times are mostly the simulated time of Ignav**: 3.6 s of a one-way search and 7.6 s of a round trip are a fixed wait in its stand-in, taken from a few real calls. So the run proves SkyRoute's own part, what it adds under load and with a site failing. It does not prove how fast the real Ignav is or how often it is slower. Only real searches show that, on the dashboard "Search across providers".

| Step | Searches, all good | Median | p95 | Longest | Own work, p95 | Target |
| --- | --- | --- | --- | --- | --- | --- |
| New, one way | 200 | 3,633 ms | 3,691 ms | 3,713 ms | 42 ms | p95 under 5,000 ms; own work under 200 ms |
| New, round trip | 200 | 7,631 ms | 7,683 ms | 7,745 ms | 22 ms | p95 under 10,000 ms; own work under 200 ms |
| Stored | 500 | 115 ms | 128 ms | 140 ms | 16 ms | p95 under 300 ms |
| Live details of a SkyRoute Air offer | 100 | 110 ms | 116 ms | 149 ms | - | p95 under 300 ms |
| New, one way, SkyRoute Air failing | 200 | 3,632 ms | 3,646 ms | 3,916 ms | 20 ms | p95 under 5,000 ms; own work under 200 ms |
| New, round trip, SkyRoute Air failing | 200 | 7,637 ms | 7,664 ms | 7,680 ms | 24 ms | p95 under 10,000 ms; own work under 200 ms |
| 20 at once, 70 times | 1,400 | 3,645 ms | 3,665 ms | 3,723 ms | 29 ms | Ignav at most 4,600 ms |
| Largest stored answer | 20 | 119 ms | 124 ms | 127 ms | 11 ms | None; under 1,000 ms |
| Largest load on memory | 20 | 1,982 ms | 1,995 ms | 1,996 ms | - | The memory rules |

- 100 ms of a stored search and of live details are the fixed wait of SkyRoute Air's stand-in, which is always asked live.
- The slowest of the 70 rounds took 3,727 ms. No failure in 70 rounds does not prove that a rare one is impossible: a failure that comes once in 23 rounds would show up with a probability of 95%.
- Largest answer of Ignav, 200 offers: 1,497,146 bytes from its stand-in to the adapter and 939,048 bytes from the adapter to `search-service`. SerpApi's was 1,870,450 bytes and SkyRoute Air's 1,870,055, of the 2 MB that `search-service` reads at most.

| Container | Limit | Highest memory | Heap used | On disk (swap) | Times at its limit |
| --- | --- | --- | --- | --- | --- |
| `search-service` | 832 MB | 704 MB | 252 MB | none | 0 |
| `api-gateway` | 512 MB | 344 MB | 44 MB | none | 0 |
| `provider-ignav` | 512 MB | 415 MB | 76 MB | none | 0 |

Every earlier complete run met the time targets too, but two of them found a memory problem:

- `search-service` filled its earlier limit of 704 MB. The cause was memory that the C library keeps outside the heap. `MALLOC_ARENA_MAX=2` in its image makes that part smaller. The next run passed with 31 MB free, which was not much, so the limits were raised: `search-service` to 832 MB, Ignav's stand-in to 512 MB, the other two to 448 MB and Grafana to 384 MB.
- With an HTTP client for each call to a site, `search-service` ran out of its 384 MB of heap in the last step and `provider-ignav` filled its 512 MB. Now one client is shared again and replaced only after a call that ended early (`docs/learning/phase-2-three-sites-at-once.md`).

Look at these values again after U5 and U6.

## Files

| File | Use |
| --- | --- |
| `search.js` | The steps, checks and targets, for k6 |
| `load.settings` | Settings of the test's own stack; only names, numbers and `false` |
| `large-answers.pl` | Makes the large answers of the stand-ins |
| `container-memory.sh` | Reads the memory of a container, inside it |
| `span-times.pl` | Reads the times of each part from a trace |

The scripts use Perl, which comes with Git Bash and with Ubuntu.
