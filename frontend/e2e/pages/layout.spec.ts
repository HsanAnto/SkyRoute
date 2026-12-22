import { Page } from '@playwright/test';
import { address, cards } from '../support/pages';
import { expect, test } from '../support/test';

test.use({ viewport: { width: 320, height: 640 } });

/** WCAG asks for no sideways scrolling at this width, and touch targets have at least 44 by 44 px on mobile. */
async function expectFits(page: Page): Promise<void> {
  const width = await page.evaluate(() => document.documentElement.scrollWidth);
  expect(width, 'the page does not scroll sideways').toBeLessThanOrEqual(320);

  const small = await page.evaluate(() =>
    [...document.querySelectorAll<HTMLElement>('button, a[href], [role=radio]')]
      .filter(
        (element) => element.offsetParent !== null && !element.closest('.sr-only, app-skip-link'),
      )
      .map((element) => {
        const boxes = [element, ...element.querySelectorAll('.mat-mdc-button-touch-target')].map(
          (part) => part.getBoundingClientRect(),
        );
        const size = (side: 'width' | 'height') => Math.max(...boxes.map((box) => box[side]));
        return { name: element.dataset['testid'], width: size('width'), height: size('height') };
      })
      .filter(({ width, height }) => width < 44 || height < 44),
  );
  expect(small, 'touch targets under 44 px').toEqual([]);
}

test('the search page fits in 320 px, also with messages and the passenger sheet', async ({
  page,
}) => {
  await page.goto('/');
  await page.getByTestId('search-flights').click();
  await expect(page.getByText('Choose an airport from the list.')).toHaveCount(2);
  await expectFits(page);

  await page.getByTestId('passengers').click();
  const sheet = page.getByRole('dialog', { name: 'Passengers' });
  await expect(sheet).toBeVisible();
  await expectFits(page);
  await sheet.getByRole('button', { name: 'Add adult' }).click();
  await sheet.getByRole('button', { name: 'Done' }).click();
  await expect(page.getByTestId('passengers')).toContainText('2 adults');
  await expect(page.getByTestId('passengers')).toBeFocused();
});

test('the results page fits in 320 px', async ({ page }) => {
  await page.goto(address('/results'));
  await expect(cards(page)).toHaveCount(2);

  await expectFits(page);
});
