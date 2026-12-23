# Phase Check - Construction to Operation

Checked on 2026-12-22, at the close of phase 1, on `main` at `ca48650`, from a single CI Pipeline run. The check of phase 0 is in the Git history of this file.

## Verdict

**Phase 1 passes: its four Units are built, tested and merged, and nothing in its scope is open.**

**Not ready for the Construction to Operation transition, as expected.** Units 5 to 12 (phases 2 and 3) are not built, so the cross-Unit gate cannot pass yet. This check repeats after the last Unit.

## Phase 1

| Condition | Result |
| --- | --- |
| Backlog stories F1-1 to F1-7 | All built |
| Phase demo: search BOG to MAD and see real prices | Done on 2026-12-22 with the real Ignav: 50 offers one way in USD, and a round trip in COP |
| Targets | Every row of the matrix is met or met after a fix (`construction/build-and-test/build-and-test-summary.md`). The targets of 95% of the searches under 5 s and 10 s belong to phase 2 and are not proven yet |
| Checks by hand | NVDA, 200% zoom and grayscale passed |
| CI on `main` | Every check green at `ca48650`; SonarCloud passes with no open Blocker or Critical issue |
| Learning plan | Nine notes for phase 1 in `docs/learning/` |
| Real Ignav calls | Off by default, and off after the checks |

## Checks

| Check | Result |
| --- | --- |
| All Units built and tested | 4 of 12 (U1 to U4). Next in the delivery plan order: U7, U6, U5, U8, U9, U10, U11, U12. The design of U10 is started and paused until its turn |
| Code-generation findings resolved | The last code review of each of the four Units accepts it. What stays open is listed under Known limitations of `construction/build-and-test/build-and-test-summary.md` |
| Cross-Unit FR/NFR/AC gate | Pass for the scope of phases 0 and 1, with no broken reference; fail for the intent: 139 IDs of phases 2 and 3 are not covered yet (`construction/build-and-test/cross-unit-traceability.md`) |
| CI gates enforce the Build and Test commands | Yes: each `mvnw verify`, the frontend checks, `verify.sh`, the browser tests and the scans run in CI, and the seven checks are required on `main` (`construction/ci-pipeline/quality-gates.md`). `measure-search.sh` is local only |
| Traceability files present | Present for the four built Units |

## Carried to phase 2

- F2-10: a setting for the calls already used, so that the lifetime counter can match Ignav's own figure (9 real calls; SkyRoute counts 7).
- F2-11: end-to-end search time by trip type, measured at the gateway, to verify the 95% targets together with k6.
- The open design question of U7: show the results of faster providers first, or wait for the slowest. Not decided.

## Human approval

- [ ] Phase 1: approved by the owner with the merge of the pull request that brings this check
- [ ] Reviewed at the end of the intent, after the last Unit
