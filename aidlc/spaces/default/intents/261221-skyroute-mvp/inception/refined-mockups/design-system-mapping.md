# Design System Mapping - SkyRoute MVP

Upstream inputs: `ideation/rough-mockups/wireframes.md` (built on Angular Material), `inception/practices-discovery/team-practices.md` (Angular standalone components, signals, ESLint, Prettier, axe in CI), `inception/requirements-analysis/requirements.md` (NFR14 contrast and keyboard). Answers: `refined-mockups-questions.md` Q1 (theme), Q2 (breakpoints), Q6 (formats).

## 1. Theme

Angular Material 3 theme `skyroute`, generated once with Material's theme schematic from the seed colors below, with light and dark variants. The dark variant applies through `prefers-color-scheme: dark` (Q1); there is no manual toggle in the MVP.

| Token | Light | Dark | Use |
| --- | --- | --- | --- |
| primary | #0B5CAD | #9CCBFF | Buttons, links, active traveler, focus ring |
| on-primary | #FFFFFF | #00315F | Text on primary |
| tertiary (warm accent) | #8A4B00 | #FFB870 | Tag text "Cheapest", "Fastest", "Best" |
| tertiary-container | #FFE8CC | #3A2500 | Tag background |
| error | #B3261E | #F2B8B5 | Field errors, error chips |
| surface | #FFFFFF | #121417 | Page background |
| surface-variant | #F1F4F8 | #1D2126 | Cards, filter column |
| on-surface | #1A1C1E | #E2E2E6 | Body text |
| outline | #6F7780 | #8C939C | Borders, free-seat outline |

Contrast targets (to be confirmed by axe in CI and a manual check of the tags): body text and tag text at least 4.5:1 in both modes; outlines, focus ring and seat symbols at least 3:1 against their background. The seed values above are chosen to meet those targets; if axe reports a failure, the token changes, never the target.

Typography: Material 3 type scale with the Roboto Flex font (bundled, no external font request); prices and booking codes use `font-variant-numeric: tabular-nums`; the booking code uses Roboto Mono.

Spacing and shape: 4 px grid; cards 12 px radius; touch targets at least 44 x 44 px on mobile.

## 2. Breakpoints (Q2)

| Name | Width | Angular CDK query | Layout |
| --- | --- | --- | --- |
| mobile | < 600 px | `(max-width: 599.98px)` | One column, bottom sheets, bottom action bars |
| tablet | 600 to 1023 px | `(min-width: 600px) and (max-width: 1023.98px)` | One column, side drawer for filters |
| desktop | >= 1024 px | `(min-width: 1024px)` | Two columns (filters or summary beside content) |

Breakpoints are read with the CDK `BreakpointObserver` into a signal shared by the layout components.

## 3. Component mapping

| SkyRoute component | Angular Material / CDK building blocks | Notes |
| --- | --- | --- |
| App shell | `mat-toolbar`, `mat-menu` (user menu), skip link (custom) | Footer is plain HTML `footer` |
| AirportField | `mat-form-field` + `matInput` + `mat-autocomplete` | Debounced signal input |
| PassengerPicker | `mat-menu` (tablet, desktop), `MatBottomSheet` (mobile), `mat-icon-button` | Custom content |
| Trip type | `mat-radio-group` | |
| Dates | `mat-datepicker` | Travel dates only, not birth date |
| Cabin, currency, sort | `mat-select` | |
| ProviderStatusStrip | `mat-chip-set` with non-interactive `mat-chip` | Not `mat-chip-listbox` |
| OfferCard | `mat-card`, `mat-expansion-panel` (sites list), `mat-button` | Tags are `mat-chip` with tertiary colors |
| Filters | `mat-checkbox`, `mat-slider`, `mat-sidenav` (tablet), `MatBottomSheet` (mobile) | |
| Skeletons | Custom CSS shimmer, disabled under `prefers-reduced-motion` | |
| SeatMap | CDK `FocusKeyManager`, `mat-tab-group` (flights), custom grid | Custom component |
| TravelerList | `mat-selection-list` (single) on desktop, `mat-chip-listbox` on mobile | |
| HoldTimer | Custom, sticky header | |
| BirthDateField | Three `matInput` inside one `mat-form-field`-styled fieldset | Custom control implementing `ControlValueAccessor` |
| Card fields, email, names | `mat-form-field` + `matInput` | |
| PayButton | `mat-flat-button` with `mat-progress-spinner` | |
| Dialogs | `MatDialog` (`role: 'alertdialog'` for cancel and price change) | |
| Messages | `mat-error` for fields; page-level messages as a custom `sr-notice` with icon | No snackbars for errors (they disappear) |
| My bookings | `mat-table` (tablet, desktop), `mat-card` list (mobile) | |

## 4. Formats (Q6)

| Value | Format | Example |
| --- | --- | --- |
| Date | `d MMM y`, English | 10 Mar 2027 |
| Time | 24-hour, airport local time | 15:35; next-day arrival adds "+1" |
| Duration | `Hh Mm` | 10h 10m |
| Money | ISO code, space, amount with grouping and the currency's decimals | USD 1,250.00; EUR 1,149.90; COP 4,980,000 |
| Converted money | Adds "approx." | USD 1,310.00 approx. |

One Angular pipe per value (`srDate`, `srTime`, `srDuration`, `srMoney`), fixed to the `en-US` locale so the output does not depend on the browser. `srMoney` takes the API's decimal string and never converts it to a floating-point number for display.

## 5. Icons

Material Symbols (outlined), bundled. Every icon next to a word is `aria-hidden="true"`; status icons: `check_circle` ok, `history` cached, `block` quota used up, `error` error, `schedule` timed out.

## Assumptions & Open Questions

- Roboto Flex and Material Symbols are served from the app bundle, not from a font CDN, so the app works offline in the Compose stack.
- No custom design system exists; Angular Material is the design system for this intent.
