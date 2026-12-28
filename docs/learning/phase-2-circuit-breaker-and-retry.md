# Phase 2 - Circuit breaker with a retry

## What it is

A *circuit breaker* watches the calls to one site. After too many failures it *opens*: for a while the site is not called at all. Then one call, the *trial*, is let through. If it works the circuit *closes* and everything is as before; if it fails the circuit stays open for another while.

A *retry* repeats a call that failed. The two pull in opposite directions: a retry calls a failing site more, a circuit calls it less. They have to know about each other.

## Why SkyRoute uses it

A site that is down costs every search its full time limit. After 5 failures in 10 calls the search stops waiting for it and shows the others. A single failure is often gone 200 ms later, so a fast one is repeated once. Each call to Ignav or SerpApi can use the free allowance, so the retry needs a reservation of its own.

## How it is implemented here

- One Resilience4j `CircuitBreaker` for each site: the last 10 calls, 50%, open for 30 s, one trial, no limit of time for the trial.
- The use case sees only a port that gives a *pass* or nothing. A pass ends once, as good, failed or given back.
- Our code checks the state before it tells the library how a pass ended. The check and the count happen under one short lock for each site.
- A retry asks for a new pass and gets one only from a closed circuit, so it is never the trial.
- The circuit gets a clock that never goes back, made from `System.nanoTime()`. Tests give it one they move.
- The retry is in the application layer and not a Resilience4j `Retry`, because each attempt reserves and settles its own call.

## How it is tested

`SiteCircuitTest` uses the real library and a clock under control: when it opens, 50 threads for one trial, each way a trial can end, late calls and the retry. `AskSiteTest` covers the order of circuit, place, reservation, call and settlement with fake ports. Both are written before the code.

## Spike

The spike asks whether there is one trial at a time under 50 threads, whether a trial that is given back leaves the next search free to try, whether late calls can be left out, and whether the circuit follows a clock that the test controls.

### Outcome (run 2026-12-28)

`resilience4j-circuitbreaker` 2.4.0, the version of the modules already in use, on Java 25.

| Question | Result |
| --- | --- |
| 9 failures of 9, then the 10th | Closed, then open |
| 5 failures, then 5 good calls | Opens at the 10th call, which is a good one: only the share counts |
| One trial among 50 threads, 500 rounds | Exactly one in every round |
| The trial is given back, 500 rounds of 50 threads | The next search gets it, exactly one in every round |
| A trial that never ends | Nobody else gets it, also 5 h later. So every pass must end |
| Clock | 29.999 s and 30.000 s: refused. 30.001 s: trial. No real time was needed |
| Clock set back by one hour while open | Still refused after 31 s. This is why it gets a clock that never goes back |

*Late calls* started while the circuit was closed and end during the trial:

| The late call ends | Library alone | With the check of our code |
| --- | --- | --- |
| Good | Closes the circuit | Nothing changes |
| Failed | Opens the circuit again | Nothing changes |
| Given back | Lets a second trial through | Nothing changes |

A trial that is given back twice would also let two through, so a pass ends only once.

Then 50 threads took passes and ended them at random for 10 s while the clock moved:

| | Trials | Most at the same time | Circuit moved by a late call |
| --- | --- | --- | --- |
| With our check | 20,734 | 1 | 0 times |
| Library alone (the control) | 44,348 | 8 | 4,440 times |

The library gives back a trial as the design expects, so our code does not have to count trials.
