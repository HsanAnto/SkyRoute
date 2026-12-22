import { AxeBuilder } from '@axe-core/playwright';
import { Page } from '@playwright/test';
import { address, cards } from '../support/pages';
import { expect, test } from '../support/test';

/** The five states of NFR14.1, each checked with the system set to light and to dark. */
const STATES: { name: string; open: (page: Page) => Promise<void> }[] = [
  {
    name: 'the search page',
    open: async (page) => {
      await page.goto('/');
      await expect(page.getByTestId('search-form')).toBeVisible();
    },
  },
  {
    name: 'the search page with errors',
    open: async (page) => {
      await page.goto(address('/', { depart: '2020-01-01', cabin: 'BED' }));
      await page.getByTestId('airport-to').fill('zzz');
      await page.getByTestId('search-flights').click();
      await expect(page.getByText('Choose an airport from the list.')).toBeVisible();
    },
  },
  {
    name: 'the open passenger panel',
    open: async (page) => {
      await page.goto('/');
      await page.getByTestId('passengers').click();
      await expect(page.getByRole('dialog', { name: 'Passengers' })).toBeVisible();
    },
  },
  {
    name: 'the results page with cards',
    open: async (page) => {
      await page.goto(address('/results'));
      await expect(cards(page)).toHaveCount(2);
    },
  },
  {
    name: 'the empty results page',
    open: async (page) => {
      await page.goto(address('/results', { to: 'EZE' }));
      await expect(page.getByTestId('notice-text')).toBeVisible();
    },
  },
];

for (const { name, open } of STATES) {
  test(`axe finds nothing serious on ${name}, light and dark`, async ({ page }) => {
    for (const colorScheme of ['light', 'dark'] as const) {
      await page.emulateMedia({ colorScheme, reducedMotion: 'reduce' });
      await open(page);
      await expect(page.locator('app-root')).toHaveAttribute('data-theme', colorScheme);

      const { violations } = await new AxeBuilder({ page }).analyze();

      const serious = violations.filter(
        ({ impact }) => impact === 'serious' || impact === 'critical',
      );
      expect(
        serious.map(({ id, nodes }) => `${colorScheme} ${id}: ${nodes.map(({ html }) => html)}`),
      ).toEqual([]);
    }
  });
}
