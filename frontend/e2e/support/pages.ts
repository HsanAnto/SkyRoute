import { expect, Locator, Page } from '@playwright/test';
import { addDays, CalendarDate, localDay, toIso } from '../../src/app/shared/search/calendar-date';
import { formatDate } from '../../src/app/shared/format/formats';

/** A day of the traveler, counted from the real one. */
export function day(ahead: number): CalendarDate {
  return addDays(localDay(new Date()), ahead);
}

/** The address of a search with every value given; `change` replaces some of them, and `null` leaves one out. */
export function address(
  path: '/' | '/results',
  change: Record<string, string | null> = {},
): string {
  const values: Record<string, string | null> = {
    from: 'BOG',
    to: 'MAD',
    depart: toIso(day(60)),
    return: toIso(day(74)),
    adults: '1',
    children: '0',
    infants: '0',
    cabin: 'ECONOMY',
    currency: 'USD',
    ...change,
  };
  const given = Object.entries(values).filter((entry): entry is [string, string] => !!entry[1]);
  return `${path}?${new URLSearchParams(given)}`;
}

export function cards(page: Page): Locator {
  return page.getByTestId('offer-card');
}

export function heading(page: Page): Locator {
  return page.getByRole('heading', { level: 1 });
}

export async function chooseAirport(
  page: Page,
  field: 'From' | 'To',
  text: string,
  option: RegExp,
) {
  await page.getByRole('combobox', { name: field, exact: true }).fill(text);
  await page.getByRole('option', { name: option }).click();
}

export async function typeDate(page: Page, field: 'Depart' | 'Return', date: CalendarDate) {
  await page.getByRole('textbox', { name: field, exact: true }).fill(formatDate(date));
}

export async function expectOpened(page: Page, path: string): Promise<void> {
  await expect(page).toHaveURL(new URL(path, page.url()).href);
}

/** The pages keep nothing in the browser (NFR15.1). */
export async function expectNothingStored(page: Page): Promise<void> {
  const kept = await page.evaluate(async () => ({
    cookies: document.cookie,
    local: localStorage.length,
    session: sessionStorage.length,
    databases: (await indexedDB.databases()).length,
    caches: (await caches.keys()).length,
  }));
  expect(kept).toEqual({ cookies: '', local: 0, session: 0, databases: 0, caches: 0 });
  expect(await page.context().cookies()).toEqual([]);
}
