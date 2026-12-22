import { Page } from '@playwright/test';
import { formatDate } from '../../src/app/shared/format/formats';
import { address, cards, day, heading } from '../support/pages';
import { expect, expectSeparateFromSkyRoute, test } from '../support/test';

/** Presses Tab until this element has the focus, and checks at every stop that the focus can be seen. */
async function tabTo(page: Page, testId: string, key: 'Tab' | 'Shift+Tab' = 'Tab'): Promise<void> {
  for (let presses = 0; presses < 40; presses++) {
    await page.keyboard.press(key);
    const focused = await page.evaluate(visibleFocus);
    expect(focused.visible, `the focus is visible on ${focused.name}`).toBe(true);
    if (focused.name === testId) {
      return;
    }
  }
  throw new Error(`Tab does not reach ${testId}`);
}

/** Runs in the page: a ring of its own, the ring Material draws inside a control, or the frame of a field. */
function visibleFocus(): { name: string; visible: boolean } {
  const element = document.activeElement as HTMLElement;
  const name =
    element.dataset['testid'] ??
    element.closest('[data-testid]')?.getAttribute('data-testid') ??
    element.tagName;
  const ring = getComputedStyle(element);
  const outlined = ring.outlineStyle !== 'none' && parseFloat(ring.outlineWidth) > 0;
  const material = [
    element,
    ...(element.closest('mat-radio-button') ?? element).querySelectorAll('*'),
  ]
    .map((part) => getComputedStyle(part, '::before'))
    .some(
      (style) =>
        style.content !== 'none' &&
        style.display !== 'none' &&
        parseFloat(style.borderTopWidth) >= 2,
    );
  const field = !!element.closest('mat-form-field.mat-focused');
  return { name, visible: element.matches(':focus-visible') && (outlined || material || field) };
}

test('searches and shows more with the keyboard alone', async ({ page }) => {
  await page.goto('/');
  await page.getByTestId('search-form').waitFor();
  await tabTo(page, 'airport-from');
  await page.keyboard.type('bog');
  await page.getByRole('option', { name: /\(BOG\)/ }).waitFor();
  await page.keyboard.press('ArrowDown');
  await page.keyboard.press('Enter');
  await expect(page.getByTestId('airport-from')).toHaveValue('Bogota (BOG)');

  await tabTo(page, 'airport-to');
  await page.keyboard.type('gru');
  await page.keyboard.press('Tab');
  await expect(page.getByTestId('airport-to')).toHaveValue(/\(GRU\)$/);

  await tabTo(page, 'trip-round-trip', 'Shift+Tab');
  await page.keyboard.press('ArrowUp');
  await expect(page.getByRole('radio', { name: 'One way' })).toBeChecked();
  await tabTo(page, 'depart');
  await page.keyboard.press('ControlOrMeta+a');
  await page.keyboard.type(formatDate(day(60)));

  await tabTo(page, 'passengers');
  await page.keyboard.press('Enter');
  await expect(page.getByRole('button', { name: 'Add adult' })).toBeFocused();
  await page.keyboard.press('Enter');
  await page.keyboard.press('Escape');
  await expect(page.getByTestId('passengers')).toBeFocused();
  await expect(page.getByTestId('passengers')).toContainText('2 adults');

  await tabTo(page, 'search-flights');
  await page.keyboard.press('Enter');
  await expect(heading(page)).toBeFocused();
  await expect(cards(page)).toHaveCount(20);

  await tabTo(page, 'show-more');
  await page.keyboard.press('Enter');
  await expect(cards(page).nth(20)).toBeFocused();

  await tabTo(page, 'book');
});

test('opens a booking link with the keyboard', async ({ page }) => {
  await page.goto(address('/results'));
  await expect(cards(page)).toHaveCount(2);
  await tabTo(page, 'book');
  const opened = page.waitForEvent('popup');
  await page.keyboard.press('Enter');

  await expectSeparateFromSkyRoute(await opened);
});
