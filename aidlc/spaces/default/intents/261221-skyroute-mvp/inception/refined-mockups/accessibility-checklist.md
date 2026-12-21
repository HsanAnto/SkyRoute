# Accessibility Checklist - SkyRoute MVP

Target: WCAG 2.1 AA (NFR14). Upstream inputs: `inception/requirements-analysis/requirements.md` (NFR14), `inception/user-stories/stories.md` (AC2.2.4, AC3.6.1, AC3.9.3, AC4.2.3, AC4.8.1, AC4.11.2), `ideation/rough-mockups/wireframes.md` (accessibility notes per screen), `inception/practices-discovery/team-practices.md` (axe in CI, Playwright). Answers: `refined-mockups-questions.md` Q1 to Q6.

How each item is verified: **axe** (automated in `ci-frontend.yml` and in Playwright runs, no serious or critical violations), **PW** (a Playwright keyboard test), **Manual** (checked at the phase review with a screen reader: NVDA on Windows).

## Perceivable

| # | Check | Where | Verified by |
| --- | --- | --- | --- |
| P1 | Text contrast at least 4.5:1 and UI parts at least 3:1, in light and in dark mode | All screens, both themes (Q1) | axe in both color schemes |
| P2 | Status never by color alone: provider chips, tags, seat states, booking status use words, symbols or patterns | S2, S3, S7 | Manual, axe |
| P3 | Every icon beside a word is hidden from screen readers; icon-only buttons have a name | All | axe |
| P4 | "+1", "approx." and the swap button have spoken equivalents ("next day", "approximately", "Swap From and To") | S1, S2 | Manual |
| P5 | Layout works at 200% zoom and at 320 px width without horizontal scrolling, except the seat map and provider strip, which scroll in one direction | All | Manual |
| P6 | Skeleton animation stops under `prefers-reduced-motion` | S2, S3, S7 | Manual |

## Operable

| # | Check | Where | Verified by |
| --- | --- | --- | --- |
| O1 | Everything works with the keyboard alone, in visual order, with a visible 2 px focus ring | All | PW per phase |
| O2 | Skip link is the first focusable element | All | PW |
| O3 | Seat map: arrow keys, Home/End, Enter/Space; no keyboard trap | S3 | PW |
| O4 | Dialogs and bottom sheets trap focus, close with Escape, and return focus to the opener | S1, S2, S3, S7 | PW |
| O5 | Touch targets at least 44 x 44 px on mobile | All | Manual |
| O6 | Seat hold time limit: essential exception (WCAG 2.2.1). The 10-minute hold protects seats for other travelers, and extending it would hold seats from them, so it is not adjustable. Mitigations: countdown always visible, "2 minutes left" announced, typed data kept on expiry, one action to start again (Q3) | S5 | Manual, PW for the kept data |
| O7 | No content flashes; no auto-advancing focus between date-of-birth inputs | S5 | Manual |

## Understandable

| # | Check | Where | Verified by |
| --- | --- | --- | --- |
| U1 | `lang="en"` on the page | All | axe |
| U2 | Every input has a visible label; hints and errors linked with `aria-describedby` | S1, S5 | axe |
| U3 | Errors say what is wrong and how to fix it (messages M1 to M29 in `interaction-spec.md`), in text, not only a red border | S1, S3, S5, S7 | Manual |
| U4 | On a failed submit, focus moves to the first field in error | S1, S5 | PW |
| U5 | Steppers prevent impossible passenger mixes instead of reporting them later | S1 | PW |
| U6 | Paying and cancelling ask for an explicit action; cancelling is confirmed in a dialog; a price change is confirmed before paying | S3, S5, S7 | PW |
| U7 | The same components carry the same names on every screen (header, "My bookings", "Search flights") | All | Manual |

## Robust

| # | Check | Where | Verified by |
| --- | --- | --- | --- |
| R1 | Landmarks: header, nav or complementary for filters and summary, main, footer; one h1 per page | All | axe |
| R2 | Live regions: result count and partial line (polite), hold warning (polite), hold expiry (assertive), booking status change after cancel (polite); each announced once | S2, S5, S7 | Manual |
| R3 | Custom controls (seat grid, birth date, traveler list) expose role, name, state and value | S3, S5 | axe, Manual |
| R4 | Keycloak login theme keeps Keycloak's labelled form and passes axe in both color schemes | S4 | axe |

## Per-phase gate

| Phase | Must pass before the phase review |
| --- | --- |
| 0 | P1, O1, O2, U1, R1 on the shell |
| 1 | Phase 0 items plus P4, U2 to U5 on S1 and S2 |
| 2 | Plus P2, P3, P6, O4, R2 on S2 |
| 3 | Plus O3, O5 to O7, U6, R3, R4 on S3 to S7 |

## Assumptions & Open Questions

- The screen-reader check uses NVDA with Firefox or Chrome on the owner's Windows machine; VoiceOver is not part of this intent.
