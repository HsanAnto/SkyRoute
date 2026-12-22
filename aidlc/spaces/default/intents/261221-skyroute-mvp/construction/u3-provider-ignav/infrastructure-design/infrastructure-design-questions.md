# Infrastructure Design - u3-provider-ignav - Questions

Inputs read: `construction/u3-provider-ignav/nfr-design/` (all designs and the review), `construction/u3-provider-ignav/functional-design/functional-spec.md`, `inception/domain-design/components.md`, `inception/contract-design/contract-summary.md`, `infra/docker-compose/` (Compose file, README, stand-in files), `scripts/`, `.github/workflows/`.

Already settled and not asked again: local only on Docker Compose; no cloud resource; the key and the switch in `infra/docker-compose/.env`, off by default; the five time limits as settings; the check scripts stop when real calls are on; no alerts and no new dashboard; no key in CI; rollback by reverting the squash commit.

## Q1. [Architect] The findings on the quality design

The review found the design sound, with no critical or major points and 11 minor ones. None changes a decision you made. The ones you could notice:
- Two rare cases where a second press answers "try again" although the first one got the link: the first press used almost all its time, or the stored search ended during the lookup. I would accept both and write them down, because pressing or searching again solves them.
- `localhost.` with a final dot could pass the link check: corrected.
- Changes to the stand-in's files did not run the adapter's tests in CI: corrected.
- The others are missing or unclear details for the code.

A. Correct all 11 now, accepting the two rare cases
B. Correct all 11 now, accepting the two rare cases, and from here on correct review findings of this Unit without asking, as long as they change no decision of yours; each correction is listed for you at the next question or checkpoint
C. Leave the design as it is and carry them into the code plan
X. Other (please specify)

[Answer]: B. Correct all 11 now, accepting the two rare cases, and from here on correct review findings of this Unit without asking, as long as they change no decision of yours; each correction is listed for you at the next question or checkpoint

## Ambiguity check

- Q1: a finding that would change an earlier answer, a requirement's target or the scope is still asked.
- No open choice is left: every other point follows from decisions already made.

## Consolidated Summary Confirmation

- Your `.env`: two new variables, `IGNAV_REAL_API` (default `false`) and `IGNAV_API_KEY` (default empty). Only the adapter's container receives them. `IGNAV_INCLUDE_AGENCIES` (default `false`) and the five time limits can also be set. `.env.example` lists the names, with no key.
- Containers: the same ones, with the same memory limits and no new port or volume. The stand-in gets more of its own 256 MB for Java and stops remembering requests, so that it can serve the 5 MB test answers.
- Stand-in: new answers in Ignav's published format for searches, links and errors, shared by Compose and the adapter's tests.
- Stack check (`verify.sh`), new steps: real calls are off; each time limit is shorter than the next; a press gives a link; a second press gives it again with no new call; a known link still answers with the adapter stopped.
- Measuring script: known links, a result of 200 offers, and 20 answers of almost 5 MB at once.
- CI: the same workflows and gates. The adapter's workflow also runs when the stand-in files change, and the end-to-end workflow tests the "stop when real calls are on" check. No key in CI, ever.
- Monitoring: the new measurements in Prometheus; no new dashboard and no alerts.
- Going back: revert the squash commit and rebuild; the quota counters stay.
- Corrected in the quality design (Q1): which Ignav errors mean "nothing found" for a search and for a link; the answer when a link cannot be read or is not safe; final dot in addresses; the key hidden in the settings' text form; the `413` answer in the contract; the missing parts of `search-service`; one metric sentence; how the 5 MB answer is created; the advice to raise the daily cap removed; the adapter's CI trigger; and the two accepted cases.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct
