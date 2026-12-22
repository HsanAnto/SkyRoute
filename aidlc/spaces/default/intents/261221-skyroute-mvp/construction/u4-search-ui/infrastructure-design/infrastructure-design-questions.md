# Infrastructure Design - u4-search-ui - Questions

Inputs read: `construction/u4-search-ui/nfr-design/` (all designs and both reviews), `construction/u4-search-ui/functional-design/functional-spec.md`, `inception/domain-design/components.md`, `inception/contract-design/contract-summary.md`, `infra/docker-compose/docker-compose.yml`, `frontend/` (image, web server, start script), `scripts/`, `.github/workflows/`.

Already settled and not asked again: local only on Docker Compose; no new container and no cloud resource; content policy written when the container starts; Chromium and Firefox on every pull request, after `verify.sh` on the same stack; Trivy also on `package-lock.json`; the airport text removed from the gateway's traces; no key in CI; rollback by reverting the squash commit.

## Q1. [Architect] The findings on the quality design

The first review stopped the design on one serious point: the check that keeps tests away from real Ignav calls would never have failed. I corrected it and five smaller points, and the second review passed. It left three small ones:
- The test of that check needs a way to imitate a script that prints nothing.
- Three lines of the traceability file still have the old wording.
- On Windows, `bash` can be the one of WSL instead of Git Bash. The tests would then stop, safely but without a clear reason.

None changes a decision of yours.

A. Correct the three now, and from here on correct review findings of this Unit without asking, as long as they change no decision of yours; each correction is listed for you at the next question or checkpoint
B. Correct the three now, and keep asking about the findings of each review
C. Leave the design as it is and carry them into the code plan
X. Other (please specify)

[Answer]: A. Correct the three now, and from here on correct review findings of this Unit without asking, as long as they change no decision of yours; each correction is listed for you at the next question or checkpoint

## Ambiguity check

- Q1: a finding that would change an earlier answer, a requirement's target or the scope is still asked.
- No open choice is left: every other point follows from decisions already made.

## Consolidated Summary Confirmation

- Containers: the same ones, with the same ports and memory limits. No new setting for you to fill in.
- Web server: the frontend's container writes `config.json` and the security headers when it starts. A bad address stops it with a message that names the setting.
- Frontend workflow (`ci-frontend.yml`), new checks: critical problems in npm packages; no script written inside the built page; and the finished container (headers, compression, "not found" answers, refused addresses).
- End-to-end workflow (`e2e.yml`): the browser tests run after `verify.sh`, on the same stack, in Chromium and Firefox. The time limit stays at 20 minutes.
- When a browser test fails, its screenshots and recording are kept for 7 days with the logs. They hold only simulated data.
- A failed browser test is not repeated by itself: it blocks the pull request, so an unstable test gets fixed.
- Stack check (`verify.sh`): one new step that looks for typed airport text in the traces.
- Gateway workflow: no edit; it runs because the gateway changes.
- On your laptop: the browser tests run with one command against the running stack. The browsers are downloaded once, about 300 MB.
- Monitoring: no new measurement, dashboard or alert. The page's calls are in Jaeger, as today.
- Going back: revert the squash commit and rebuild. No data is affected.
- Corrected in the quality design (Q1): how the test imitates a script that prints nothing, three lines of the traceability file, and the use of Git Bash on Windows.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct
