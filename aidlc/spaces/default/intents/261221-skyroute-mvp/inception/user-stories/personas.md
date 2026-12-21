# Personas - SkyRoute MVP

Sources: `inception/requirements-analysis/requirements.md` (section 1, users), `ideation/intent-capture/intent-statement.md` (target customers), answer Q1 of `user-stories-questions.md`. Priority ranking reflects which persona each phase demo serves first.

## P1. Lucia, the anonymous traveler (priority 1)

| Field | Value |
| --- | --- |
| Role | Traveler planning a trip, not signed in |
| Goals | Find the cheapest or fastest flight for a route and dates without checking several sites; go straight to the provider to buy |
| Pain points | Opening many tabs; the same flight shown at different prices with no way to tell; sites that hang or fail silently |
| Context | Desktop first, sometimes a phone; searches routes such as Bogota to Madrid; currency USD, EUR or COP |
| Served by | Phases 1 and 2: search, results, comparison, filters, provider status, "Book on..." |

## P2. Andres, the registered traveler (priority 2)

| Field | Value |
| --- | --- |
| Role | Traveler with a SkyRoute account who books on SkyRoute Air |
| Goals | Pick specific seats for everyone travelling, pay once, get a booking code, see and cancel bookings later |
| Pain points | Losing a seat while typing details; being charged twice after a slow payment; not knowing how long a seat is kept |
| Context | Books for 1 to 9 passengers (adults, children, infants on a lap); uses test cards because payments are simulated |
| Served by | Phase 3: sign-in, seat map, hold, checkout, payment, confirmation, My bookings |

## P3. Sam, the project owner (priority 3)

| Field | Value |
| --- | --- |
| Role | The solo developer who builds, runs and demonstrates SkyRoute |
| Goals | Start everything with one command; prove each phase works in a demo; keep provider usage free; see failures and traces; trust CI before merging |
| Pain points | One-time provider allowances that cannot be refilled; a 16 GB laptop; long debugging across services without a shared ID |
| Context | Runs Docker Compose locally; reviews their own pull requests; follows the learning plan in `docs/learning/` |
| Served by | Every phase: foundation, quotas, chaos mode, metrics, traces, outbox events |

## Relationships

- Lucia becomes Andres on choosing a SkyRoute Air offer and signing up at seat confirmation.
- Sam operates the system both travelers use; Sam's stories make the travelers' behavior observable and demonstrable.
