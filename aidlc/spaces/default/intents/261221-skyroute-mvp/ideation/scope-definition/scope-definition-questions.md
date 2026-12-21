# Scope Definition & Prioritization - Questions

Inputs read: `ideation/intent-capture/intent-statement.md`, `ideation/feasibility/feasibility-assessment.md`, `ideation/feasibility/constraint-register.md`, `ideation/feasibility/raid-log.md`, and `docs/07-backlog.md`.

## Q1. What your earlier answers and documents already settle

These scope points are already decided. Confirm them as a whole, or say which need changing.

- **Minimum viable scope**: phases 0 to 3 of `docs/07-backlog.md`, items F0-1 to F0-6 (F0-7 is already done), F1-1 to F1-7, F2-1 to F2-9, F3-1 to F3-11. (intent statement)
- **Priority (MoSCoW)**: every backlog item is a Must unless listed as a trim candidate. Never trimmed: chaos mode (F2-6), the provider status indicator (F2-9), the 50-thread seat test (F3-3), idempotency, the transactional outbox (F3-6) and partial results. Could (trim candidates if a phase runs over): the "Best" tag in F2-5, some secondary filters in F2-7, a static airport list instead of the open dataset in F1-2, Playwright limited to the main booking flow in F3-11, and a delete-my-data endpoint in phase 3. Won't (this intent): phases 4 and 5. (intent statement; feasibility Q6)
- **Sequencing**: dependency-first by phase (0, 1, 2, 3), phase 0 first as the walking skeleton, with backend and frontend built together in each phase. (intent statement; `docs/01-vision-and-scope.md`)
- **Deadlines**: no hard dates. The phase estimates are 1.5 / 2.5 / 3 / 4.5 weeks (11.5 in total); a phase runs over at more than one week past its estimate, and you decide trims at that phase's review. (feasibility)
- **Learning plan**: every phase also delivers a learning note in `docs/learning/` and a spike per new concept, done before that concept reaches production code. (feasibility; project rule)

A. All correct
B. Some need changing (say which and how)
X. Other (please specify)

[Answer]: A. All correct

## Q2. [Product owner] Publishing booking events before phase 4

The transactional outbox is a phase 3 item (F3-6), but the event bus (SNS and SQS on LocalStack, F4-1) is a phase 4 item. Without a bus, "every confirmed booking has its event" cannot be shown end to end in phase 3. What does phase 3 include?

A. Pull the minimum of F4-1 into phase 3: one SNS topic for booking events on LocalStack (already in the phase 0 Compose file), with the outbox publishing to it; queues, consumers and dead-letter queues stay in phase 4
B. Keep F4-1 in phase 4: the phase 3 outbox records events and a relay marks them published to a log; the real bus is connected in phase 4
C. Move the whole outbox (F3-6) to phase 4
D. Not yet defined
X. Other (please specify)

[Answer]: A. Pull the minimum of F4-1 into phase 3: one SNS topic for booking events on LocalStack (already in the phase 0 Compose file), with the outbox publishing to it; queues, consumers and dead-letter queues stay in phase 4

## Q3. [Product owner] Filtering and sorting by duration

`docs/01-vision-and-scope.md` lists filters for stops, airline, departure time, price and duration, and sorting by price, duration and best. Backlog item F2-7 lists filters for stops, airline, departure time and price only. Is a duration filter in the MVP?

A. Yes: add a duration filter to F2-7 (sorting by duration is already implied by the "Fastest" tag)
B. No: duration is used only for sorting and the "Fastest" tag; no duration filter
C. Yes, but as a trim candidate (one of the "secondary filters")
D. Not yet defined
X. Other (please specify)

[Answer]: C. Yes, but as a trim candidate (one of the "secondary filters")

## Q4. [Product owner] Starting a phase before the previous one is finished

Each phase ends with a demo. May the next phase start while small items of the previous phase are still open?

A. No: a phase starts only after the previous phase's demo works and its review is done
B. Yes for spikes and learning notes of the next phase; production code waits for the demo
C. Yes: overlap is fine as long as each demo eventually works
D. Not yet defined
X. Other (please specify)

[Answer]: B. Yes for spikes and learning notes of the next phase; production code waits for the demo

## Q5. [Product owner] When `docs/` is brought up to date

Earlier stages found four places where `docs/` no longer matches the decisions: Ignav's lifetime quota (`docs/03-providers.md`), the new phase estimates and the learning plan (`docs/07-backlog.md`), 3 providers in the search-speed criterion (`docs/01-vision-and-scope.md`), and `docs/learning/` in the repository layout (`docs/09-conventions.md`). When should these updates land?

A. In phase 0, as one documentation item, so `docs/` is right before any code is written
B. Each one in the phase where it matters (layout in phase 0, Ignav quota in phase 1, and so on)
C. At the end of Inception, once requirements and design are approved
D. Not yet defined
X. Other (please specify)

[Answer]: X. At the end of Inception, as a single documentation update before any code is written, so it also covers any further decisions made during Inception. Add a fifth change: docs/01 must say the Administrator comes after the MVP, not in phase 2 (decided in Intent Capture Q3).

## Consolidated Summary Confirmation

- Scope, priorities, phase order, estimates and the learning plan stand as listed in Q1.
- Phase 3 includes the minimum of F4-1: one SNS topic for booking events on LocalStack, with the outbox publishing to it. Queues, consumers and dead-letter queues stay in phase 4.
- A duration filter is added to F2-7 as a trim candidate (one of the secondary filters).
- The next phase's spikes and learning notes may start before the previous phase's demo; its production code waits for the demo.
- `docs/` is brought up to date at the end of Inception, in one documentation update before any code is written. It covers the Ignav lifetime quota (docs/03), the new estimates and the learning plan (docs/07), 3 providers in the speed criterion (docs/01), `docs/learning/` in the layout (docs/09), the Administrator after the MVP (docs/01), and any further Inception decisions.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct
