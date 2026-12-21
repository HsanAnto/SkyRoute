# Stakeholder Map - SkyRoute MVP

## Key Stakeholders and Their Interests

| Stakeholder | Interest | Source |
| --- | --- | --- |
| Project owner (you, the builder) | Build the system end to end, practice real distributed-systems problems, and deliver a usable product at the end of every phase | [Q4] [Q1] |

No other stakeholder was identified: you build, decide and judge the project. [Q4]

## Product Users

These are the people the product serves, not people who direct the project. [Q1]

| User | What they care about | Source |
| --- | --- | --- |
| Anonymous traveler | Finding and comparing flight prices across providers, then buying on the provider's site | [Q1] |
| Registered traveler | Booking on SkyRoute Air and managing their own bookings | [Q1] |
| Administrator | Provider status and quota usage; served in this MVP only by the status shown in search results and the local monitoring dashboards | [Q3] |

## Decision-Makers vs. Influencers

| Role | Who | Decides | Source |
| --- | --- | --- | --- |
| Decision-maker | Project owner (you) | Scope, priority, and what to trim at each phase review | [Q5] [Q7] |
| Influencers | None identified | Not applicable | [Q4] [Q5] |

## Communication Requirements

| What | When | Audience | Source |
| --- | --- | --- | --- |
| Pull request listing which parts were AI-generated and how they were validated | Every change | Project owner | [Q6] |
| Phase demo (phase 0: the stack starts with `docker compose up`, the Angular page reaches search-service through the api-gateway, one correlation ID visible end to end in Jaeger, CI green; phase 1: BOG to MAD with real prices; phase 2: comparison with one provider stopped; phase 3: seat conflict from a second session) | End of each phase | Project owner | [Q6] [Q1] [Q8] |
| Trimming decision, if a phase exceeds its estimate by more than one week | At that phase's review | Project owner | [Q7] [Q9] |

## Assumptions & Open Questions

None.
