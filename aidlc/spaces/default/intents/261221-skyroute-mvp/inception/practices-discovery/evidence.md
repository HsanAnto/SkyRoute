# Practices Discovery Evidence

Participant: `aidlc-pipeline-deploy-agent` (lead, working alone; collaborators are off for scope `mvp`, so no support contributions exist).
Project type: Greenfield (no application code; only `docs/`, `.claude/` and `aidlc/`). Commit inspected: `929cc1b`.

## Inspected

| Source | What it supplied |
| --- | --- |
| `aidlc/spaces/default/memory/project.md` | Primary source. Human-affirmed Way of Working, Walking Skeleton, Testing Posture, Deployment, Code Style, Tech Stack, 8 Forbidden and 7 Mandated rules (affirmed 2026-12-20), and the learning-plan correction (2026-12-21). |
| `aidlc/spaces/default/memory/team.md` | All sections empty: no affirmed team baseline, so this is a first run, not a re-run. |
| `aidlc/spaces/default/memory/org.md` | Suggested defaults for anything `project.md` does not settle: squash merge, `Changes reach main` line, test-after methodology and ordering, the `mvp` 80% line-coverage floor, deploy-on-merge to staging. |
| `aidlc/spaces/default/memory/phases/inception.md` | Inception guardrails (testable requirements, Given/When/Then acceptance criteria, documented origin of new requirements). |
| `docs/06-non-functional-requirements.md` | Quality targets and the testing strategy table (unit, integration, contract, frontend, end to end, load) with tools. |
| `docs/07-backlog.md` | Phases and estimates, the definition of done for every story, phase-0 stories F0-1 to F0-6, phase-1 stories F1-1 to F1-7, phase demos. |
| `docs/08-infrastructure.md` | Local Compose environment, AWS target (phase 5), the four GitHub Actions workflows and their triggers, OIDC for AWS credentials. |
| `docs/09-conventions.md` | Monorepo layout, hexagonal service structure with ArchUnit, Git workflow (protected `main`, branch prefixes, Conventional Commits, small PRs, `vX.Y.Z` tags), code style, AI-assisted development rules. |
| `<record>/aidlc-state.md` | Scope `mvp`, Greenfield, Test Strategy Standard, collaborators off; the intent covers phases 0 to 3 and names phase 0 as the walking skeleton. |
| `<record>/ideation/scope-definition/scope-document.md` | Approved phase order, the phase-boundary rule (production code waits for the previous phase's demo; spikes and learning notes may start early), the spike-before-production-code rule, the learning plan in every phase. |
| `<record>/inception/practices-discovery/practices-discovery-questions.md` | The completed interview, Q1 to Q8, and the Consolidated Summary Confirmation answered "Looks correct". |
| `git rev-parse --short HEAD` | Commit `929cc1b` for the timestamp. |

No CI configuration, build files or Git history beyond two commits exist yet, so nothing was inferred from code or pipelines.

## Inferred by the lead and kept after the interview

1. **Changes reach main: by pull request.** `project.md` says work is "merged into `main` through a pull request" and `docs/09` says `main` is protected. Recorded as stated.
2. **Self-review as a solo developer.** `docs/09` rule 1 requires a human review before merge; with one person, the author is the reviewer (full diff read plus green CI). Shown in Q1 and in the summary; confirmed.
3. **Phase-boundary and spike-first rules under Way of Working.** Taken from the approved scope document; they are practices, not new hard constraints, so they are not in `discovered-rules.md`. Shown in Q1; confirmed.
4. **Deployment is local only in this intent.** Phases 0 to 3 have no staging or production environment; AWS is phase 5. The `org.md` deploy-on-merge-to-staging default does not apply here. Shown in Q7; confirmed.
5. **Additional test types under Testing Posture** (contract, idempotency, security, ArchUnit) restate `docs/06` and `docs/09`; they are not new.
6. **discovered-rules.md holds `None.` under both headings.** Every hard constraint found is already in `project.md`, and promotion appends; the summary confirmation stated "No new hard rules", which the person confirmed.

## Interview decisions

| Question | Decision | Where it lands in `team-practices.md` |
| --- | --- | --- |
| Q1 Merge style | A. Squash: each pull request lands on `main` as one Conventional Commit. | Way of Working |
| Q2 Walking skeleton | A. Yes, in phase 0: a stub `search-service` endpoint and a stub `provider-ignav` (WireMock only); phase 1 makes them real. | Walking Skeleton |
| Q3 When tests are written | B. Mixed: test-first for domain logic and the critical behaviors (seat concurrency, idempotency, outbox, partial results); test-after for adapters and the frontend. | Testing Posture: `Methodology: custom`, evidence and ordering bullets |
| Q4 Coverage floor | C. Domain layer 80%, each service as a whole 70%. | Testing Posture |
| Q5 Frontend and end-to-end tests | A. Vitest with Angular Testing Library; axe in CI; Playwright grows with each phase (search phase 1, comparison phase 2, booking phase 3) against the Compose stack on pull requests. | Testing Posture, Deployment (CI workflows) |
| Q6 Load tests and static analysis | A. k6: search in phase 2 with one provider failing, seat hold in phase 3; SonarCloud in CI. | Testing Posture, Deployment (CI workflows) |
| Q7 Rollback and database changes | A. Agree with both: revert the squash commit on `main` and restart Compose; Flyway migrations forward-only and backward-compatible (add first, remove later). | Deployment |
| Q8 Java formatting style | B. Palantir Java Format under Spotless. | Code Style |
| Summary confirmation | "Looks correct". | All sections |

All eleven open points of the lead draft are closed: methodology (Q3), skeleton boundary (Q2), merge style (Q1), coverage floor (Q4), frontend runner, accessibility tool and Playwright scope (Q5), load tool and static analysis service (Q6), Java formatter (Q8), rollback and migration posture (Q7).

## Remaining uncertainty

- **Walking-skeleton phase boundary.** `project.md` `## Walking Skeleton` names `search-service` and `provider-ignav` without saying in which phase they arrive, while `docs/07-backlog.md` puts both in phase 1 (F1-1, F1-3). The clarified boundary (stubs in phase 0, real versions in phase 1) is recorded in `team.md` through promotion. Both layers load together and do not contradict each other, but `docs/07-backlog.md` does not yet list the two stubs under phase 0. Per the project rule that final decisions update `docs/` in the same piece of work, the phase-0 story list (or a note on F0) should gain the stub endpoint and the WireMock-only adapter; that edit belongs to a later stage (requirements or units generation), not to this one.
- **Coverage floor versus the `org.md` default.** The `mvp` scope default is an 80% line-coverage floor; the affirmed posture is 80% for the domain layer and 70% for each service as a whole. The team rule is narrower and explicit, so Build and Test should verify the affirmed floors. If the engine applies the `org.md` 80% floor to whole services regardless, that conflict surfaces at Build and Test and needs a human decision there.
- **`docs/06` tool choices.** `docs/06-non-functional-requirements.md` still says "Jest or Vitest", "k6 or Gatling", "Lighthouse or axe" and "SonarQube or SonarCloud". The interview settled each one; `docs/06` should be narrowed to the chosen tools in the same piece of work, outside this stage's declared artifacts.
- **Partial-results test-first scope.** "Partial results" (search returning what the responding providers gave when one fails or times out) is listed as a test-first behavior; its exact test boundary (domain aggregation versus the fan-out in the application layer) is left to Functional Design and Code Generation.
