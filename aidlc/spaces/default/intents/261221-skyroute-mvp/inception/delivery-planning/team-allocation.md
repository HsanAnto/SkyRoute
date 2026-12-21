# Team Allocation - SkyRoute MVP

A Bolt is one build pass over one Unit of Work that ends in something that runs and is checked. A mob is the group that builds a Bolt together; here it is one person working with AI agents.

Inputs: `bolt-plan.md`, `inception/practices-discovery/team-practices.md` (solo developer; the author is the reviewer), scope `mvp` (Team Formation did not run).

## Mob

| Role | Who |
| --- | --- |
| Builder and reviewer | The project owner (solo developer) |
| Code generation | aidlc-developer-agent (AI) |
| Design support | aidlc-architect-agent for Functional, NFR and Infrastructure Design of each Unit |
| Test support | aidlc-quality-agent for Build and Test |

Review: the owner reads the full diff and requires green CI before every squash merge (team practices). No Program Board is needed with a single team.

## Bolt to mob

| Bolt | Unit | Mob | Notes |
| --- | --- | --- | --- |
| B1 | U1 u1-walking-skeleton | Owner with aidlc-developer-agent | Skeleton checkpoint approved by the owner |
| B2 | U2 u2-search-service | Owner with aidlc-developer-agent | |
| B3 | U3 u3-provider-ignav | Owner with aidlc-developer-agent | Needs the Ignav key for the demo only |
| B4 | U4 u4-search-ui | Owner with aidlc-developer-agent | |
| B5 | U7 u7-multi-provider-search | Owner with aidlc-developer-agent | |
| B6 | U6 u6-skyroute-air-search | Owner with aidlc-developer-agent | |
| B7 | U5 u5-provider-serpapi | Owner with aidlc-developer-agent | Needs the SerpApi key for the demo only |
| B8 | U8 u8-comparison-ui | Owner with aidlc-developer-agent | |
| B9 | U9 u9-skyroute-air-inventory | Owner with aidlc-developer-agent | |
| B10 | U10 u10-payment-service | Owner with aidlc-developer-agent | |
| B11 | U11 u11-booking-service | Owner with aidlc-developer-agent | Largest Bolt; review in smaller pull requests |
| B12 | U12 u12-booking-ui | Owner with aidlc-developer-agent | Largest UI Bolt |

## Capacity

About 10 to 12 hours per week (`docs/07`): phase 0 about 1 week, phase 1 about 2 weeks, phase 2 about 2 weeks, phase 3 about 3 weeks, before the learning-plan overhead. These are the `docs/07` figures; the end-of-Inception documentation update revisits them.
