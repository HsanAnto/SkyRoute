import { Page } from '@playwright/test';
import { address, cards } from '../support/pages';
import { expect, test } from '../support/test';

// Sizes and times (NFR1.1, NFR1.2, NFR1.5). A time is the middle one of three, measured inside the page.

const MAX_FIRST_OPENING_BYTES = 500 * 1000;
const MAX_CARDS_MS = 1000;
const MAX_SHOW_MORE_MS = 200;

function middle(times: number[]): number {
  return times.sort((a, b) => a - b)[Math.floor(times.length / 2)];
}

test('opening the search page downloads at most 500 kB', async ({ page, origin }) => {
  const sizes: Promise<{ url: string; bytes: number }>[] = [];
  page.on('requestfinished', (request) => {
    if (new URL(request.url()).origin === origin) {
      sizes.push(
        request.sizes().then(({ responseBodySize, responseHeadersSize }) => ({
          url: request.url(),
          bytes: responseBodySize + responseHeadersSize,
        })),
      );
    }
  });

  await page.goto('/');
  // The part of the results page loads in the background once this page is idle, and counts too.
  await expect
    .poll(() => page.evaluate(loadedParts), { timeout: 10_000 })
    .toBeGreaterThanOrEqual(3);
  await page.waitForLoadState('networkidle');

  const files = await Promise.all(sizes);
  const total = files.reduce((sum, { bytes }) => sum + bytes, 0);
  test.info().annotations.push({ type: 'measured', description: `${total} bytes` });
  console.log(`      first opening: ${files.length} files, ${total} bytes`);
  expect(files.some(({ url }) => url.endsWith('.woff2'))).toBe(true);
  expect(total).toBeLessThanOrEqual(MAX_FIRST_OPENING_BYTES);
});

/** The parts that were loaded after the start files. */
function loadedParts(): number {
  return performance.getEntriesByType('resource').filter(({ name }) => /chunk-.*\.js$/.test(name))
    .length;
}

test('shows 20 cards of 200 within 1 s, and 20 more within 200 ms', async ({ page }) => {
  await page.addInitScript(noteCards);
  const [first, more]: [number[], number[]] = [[], []];
  for (let run = 0; run < 3; run++) {
    await page.goto(address('/results', { to: 'GRU', return: null }));
    await expect(cards(page)).toHaveCount(20);
    first.push(await timeOf(page, 20));

    await page.getByTestId('show-more').click();
    await expect(cards(page)).toHaveCount(40);
    more.push(await timeOf(page, 40));
  }

  const [cardsMs, moreMs] = [middle(first), middle(more)];
  test.info().annotations.push({ type: 'measured', description: `${cardsMs} ms, ${moreMs} ms` });
  console.log(`      20 cards: ${first.map(Math.round)} ms; 20 more: ${more.map(Math.round)} ms`);
  expect(cardsMs).toBeLessThanOrEqual(MAX_CARDS_MS);
  expect(moreMs).toBeLessThanOrEqual(MAX_SHOW_MORE_MS);
});

interface Noted {
  /** When this many cards were drawn. */
  readonly drawn: Record<number, number>;
  pressed: number;
}

/** Runs in the page before its own code: notes when 20 and 40 cards were drawn, and when "Show more" was pressed. */
function noteCards(): void {
  const noted: Noted = { drawn: {}, pressed: 0 };
  Object.assign(window, { noted });
  document.addEventListener('click', () => (noted.pressed = performance.now()), { capture: true });
  new MutationObserver(() => {
    const count = document.querySelectorAll('[data-testid=offer-card]').length;
    if (count > 0 && !(count in noted.drawn)) {
      noted.drawn[count] = 0;
      // The frame after the next one starts when the cards are on the screen.
      requestAnimationFrame(() =>
        requestAnimationFrame(() => (noted.drawn[count] = performance.now())),
      );
    }
  }).observe(document, { childList: true, subtree: true });
}

/** From the answer of the search, or from the press of "Show more", until this many cards were drawn. */
async function timeOf(page: Page, count: 20 | 40): Promise<number> {
  const time = await page.waitForFunction((wanted) => {
    const { noted } = window as unknown as { noted: Noted };
    const end = noted.drawn[wanted];
    const answered = performance
      .getEntriesByType('resource')
      .filter(({ name }) => name.endsWith('/api/v1/searches'))
      .map((entry) => (entry as PerformanceResourceTiming).responseEnd);
    const start = wanted === 20 ? answered[0] : noted.pressed;
    return end && start ? { ms: end - start } : null;
  }, count);
  return (await time.jsonValue())?.ms ?? Number.NaN;
}
