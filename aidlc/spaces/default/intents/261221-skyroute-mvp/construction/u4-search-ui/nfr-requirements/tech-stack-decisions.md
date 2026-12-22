# Tech Stack Decisions - u4-search-ui

Inputs: project Tech Stack and ADR 0005, `construction/u4-search-ui/functional-design/functional-spec.md` and `frontend-components.md`, `inception/requirements-analysis/requirements.md`, `inception/contract-design/contract-summary.md`, `inception/refined-mockups/design-system-mapping.md`, `inception/delivery-planning/bolt-plan.md` (B4 spikes), `nfr-requirements-questions.md`. Everything below is inside the affirmed Tech Stack and team practices; no new ADR is needed.

| Area | Choice | Why | Alternative not taken |
| --- | --- | --- | --- |
| Language and framework | Angular 22 with standalone components and signals, as in phase 0 | Already in place | - |
| Form state | Angular Signal Forms | A public API since Angular 22, checked in the installed 22.3.4. Values, errors and "was left" are signals, which is the team's rule for local state | Reactive Forms: works, but a second way to hold state beside signals. It is the fallback if the spike fails |
| Search rules, address, formats | Plain TypeScript functions with no Angular code | Used by both pages; tested without a page; the 80% coverage limit applies here | Rules inside the form component |
| Calls | The existing `ApiClient`, extended | One place for the correlation ID, the 10 s limit and the errors | A client generated from the contract: many unused parts for three calls |
| Matching the contract | Component test data is validated against `contracts/openapi/public-search.yaml` in the tests | The team practice asks for contract checks; without this, wrong test data hides a real mismatch | Trusting hand-written data |
| Components | Angular Material and its CDK: form field, autocomplete, date picker, select, radio, card, bottom sheet, overlay with focus trap | The approved mapping | - |
| Passenger panel | CDK overlay with a dialog role on tablet and desktop | A Material menu closes on Tab | `mat-menu`, as the mapping said |
| Reading and writing dates | A small date adapter of our own over calendar dates | Only two typed formats are accepted, and no time zone may move a day | Material's default adapter: reads "03/04/2027" as 4 March |
| Theme | Material 3 theme from the approved colors | `design-system-mapping.md` | The default colors of phase 0 |
| Font | `@fontsource-variable/roboto-flex`, Latin letters only, weight only | Bundled, open source, small when limited | A font site: another origin, and no offline use |
| Icons | The few Material Symbols needed, as single SVG files in the app | A few kB | The whole icon font: far over the size limit |
| Browser tests | Playwright (`@playwright/test`) in Chromium and Firefox | Team practice, Q1 | - |
| Accessibility tests | `@axe-core/playwright` inside those tests | Checks real states such as errors and the open panel, in both color modes | Only the axe command used today: it sees the page as it opens. It stays in `ci-frontend.yml` for the search page |
| Web server | The existing nginx image, with compression, cache rules and the content policy | Already in place | - |

## Spikes before production code

Each has a note in `docs/learning/` with its outcome (B4, learning plan):

| Spike | Question it answers |
| --- | --- |
| Signal Forms | Can one form hold rules between fields (return after departure, different airports), show errors only after leaving a field, accept messages from the API, and work with Material fields, the date picker and our passenger picker? |
| Vitest with Angular Testing Library | How are signals, a controlled clock, the autocomplete panel and announcements tested without a browser? |
| Playwright on Compose | Does one press open the tab and send it to the link in both browsers, how is the provider's site answered by the test, and how long does the run add to `e2e.yml`? |

## To verify before use

- The font file for Latin letters, with weight as its only axis, leaves room inside the 500 kB of NFR1.5.
- Turning off the styles placed inside `index.html` removes the script that the content policy would block, with no visible flash.
- Angular Material works under the content policy with only the exception for styles.
- Playwright and its browsers support the Node version used in CI.
