# Phase 1 - Vitest with Angular Testing Library

## What it is

Vitest runs the tests in Node.js. `jsdom` gives them a page without a browser: it has elements, events and focus, but no layout, no styles and no real navigation. Angular Testing Library draws a component there and finds elements the way a person does, by role, name and text. `user-event` types and presses like a traveler.

## Why SkyRoute uses it

Most of the behavior of the search pages is about order and time: a late answer, a 250 ms wait, a message after 2 s, focus after a press. These tests run in seconds, control the clock and do not need the stack. Only what needs a real browser goes to Playwright.

## How it is implemented here

- `ng test` runs Vitest through Angular's own builder, with `src/test-setup.ts` for the extra checks such as `toBeVisible`.
- Component tests replace the services of the page with small fakes. Service tests answer HTTP with Angular's test client.
- Time is controlled with `vi.useFakeTimers()`, and `user-event` gets `advanceTimers` so that it moves the same clock.
- "Today" comes from the `TODAY` token, which tests replace.
- Example answers are checked against `contracts/openapi/public-search.yaml`.

## How it is tested

`npm run test` and `npm run test:coverage`. The limits are 70% of all lines and 80% of the search rules, the address and the formats.

## Spike

The spike asks whether signals, a controlled clock, the autocomplete panel, announcements and the contract file can be tested without a browser.

### Outcome (run 2026-12-22)

Vitest 5.1.2, jsdom 31.3.0, Angular Testing Library 19.7.0, user-event 14.6.15. 11 tests in 4.7 s.

| Question | Result |
| --- | --- |
| Signals without Zone.js | Work; `findBy...` and `waitFor` wait for the page to be drawn again |
| Controlled clock | Works: no question at 249 ms, exactly one at 250 ms |
| Autocomplete, select and date panels | Work: options are found by role |
| Announcements | The text of the element with role `status` can be checked |
| Accessible name, description and focus | Work |
| Contract as text | Works with `import ... with { loader: 'text' }` |

- `user-event` does not send `keyCode`, and Material and the CDK read only that. The first version of the Escape test failed for this reason. Keys handled by Material are sent with `fireEvent.keyDown` and a `keyCode`, and Playwright proves them with a real keyboard.
- `jsdom` has no layout. Sizes, sideways scrolling, contrast and the content policy are tested only in the browsers.
