import { toIso } from '../../src/app/shared/search/calendar-date';
import {
  address,
  cards,
  chooseAirport,
  day,
  expectNothingStored,
  expectOpened,
  heading,
  typeDate,
} from '../support/pages';
import { expect, expectSeparateFromSkyRoute, test } from '../support/test';

const [OUT, BACK] = [day(60), day(74)];

test('searches from the empty form with the mouse and shows the offers', async ({ page }) => {
  await page.goto('/');
  await chooseAirport(page, 'From', 'bog', /\(BOG\), Colombia/);
  await chooseAirport(page, 'To', 'madrid', /\(MAD\), Spain/);
  await typeDate(page, 'Depart', OUT);
  await typeDate(page, 'Return', BACK);
  await page.getByTestId('passengers').click();
  await page.getByRole('button', { name: 'Add adult' }).click();
  await page.getByRole('button', { name: 'Done' }).click();
  await page.getByRole('button', { name: 'Search flights' }).click();

  await expect(heading(page)).toHaveAccessibleName(/^BOG to MAD .* 2 adults Economy USD$/);
  await expect(heading(page)).toBeFocused();
  await expectOpened(page, address('/results', { adults: '2' }));
  await expect(page.getByRole('heading', { name: '2 flights' })).toBeVisible();
  await expect(cards(page)).toHaveCount(2);
  const first = cards(page).first();
  await expect(first.getByTestId('slice')).toHaveCount(2);
  await expect(first.getByTestId('slice-times').first()).toContainText('BOG -> to');
  await expect(first.getByTestId('price')).toHaveText(/^\s*USD [\d,]+\.\d{2}\s*$/);
  await expect(first.getByTestId('price-total')).toHaveText('total, 2 travelers');
  await expectNothingStored(page);
});

test('opens on localhost and suggests airports when the address says 127.0.0.1', async ({
  page,
  context,
  origin,
}) => {
  const { port } = new URL(origin);
  // The guard of these tests stops every other origin; this one is the frontend under its other name.
  await context.route(
    (url) => url.host === `127.0.0.1:${port}`,
    (route) => route.continue(),
  );

  await page.goto(`http://127.0.0.1:${port}${address('/', { from: null, to: null })}`);

  await expect(page).toHaveURL(`${origin}${address('/', { from: null, to: null })}`);
  await chooseAirport(page, 'From', 'BOG', /\(BOG\), Colombia/);
  await expect(page.getByTestId('airport-from')).toHaveValue('Bogota (BOG)');
});

test('settles "BOG" when Tab follows it at once', async ({ page }) => {
  await page.goto('/');
  await page.getByRole('combobox', { name: 'From', exact: true }).pressSequentially('BOG');
  await page.keyboard.press('Tab');

  await expect(page.getByTestId('airport-from')).toHaveValue('Bogota (BOG)');
  await expect(page.getByText('Choose an airport from the list.')).toHaveCount(0);
});

test('shows 20 more cards of 200 and moves the focus to the first new one', async ({ page }) => {
  await page.goto(address('/results', { to: 'GRU', return: null }));
  await expect(page.getByRole('heading', { name: '200 flights' })).toBeVisible();
  await expect(cards(page)).toHaveCount(20);

  await page.getByRole('button', { name: 'Show more (20 of 200 shown)' }).click();

  await expect(cards(page)).toHaveCount(40);
  await expect(cards(page).nth(20)).toBeFocused();
});

test('runs the search in the address again after a reload', async ({ page }) => {
  await page.goto(address('/results'));
  await expect(cards(page)).toHaveCount(2);

  await page.reload();

  await expect(cards(page)).toHaveCount(2);
  await expect(heading(page)).toHaveAccessibleName(/^BOG to MAD/);
});

test('fills the form with "Change search", and Back returns to the offers', async ({ page }) => {
  await page.goto(address('/results'));
  await expect(cards(page)).toHaveCount(2);

  await page.getByRole('button', { name: 'Change search' }).click();
  await expect(page.getByTestId('airport-from')).toHaveValue('Bogota (BOG)');
  await expect(page.getByTestId('airport-to')).toHaveValue('Madrid (MAD)');
  await expect(heading(page)).toBeFocused();
  await expectOpened(page, address('/'));

  await page.goBack();
  await expect(cards(page)).toHaveCount(2);
  await expectOpened(page, address('/results'));
});

test('opens the booking link in a tab that knows nothing of SkyRoute', async ({ page }) => {
  await page.goto(address('/results'));
  const opened = page.waitForEvent('popup');
  await cards(page)
    .first()
    .getByRole('button', { name: 'Book on Ignav, opens in a new tab' })
    .click();

  const tab = await opened;
  await tab.waitForURL('https://www.example.com/**');
  await expectSeparateFromSkyRoute(tab);
  await expect(cards(page).first().getByTestId('book')).toBeEnabled();
  await expectNothingStored(page);
});

test('says "Link unavailable" and closes the tab when an offer has no link', async ({ page }) => {
  await page.goto(address('/results'));
  const button = cards(page).nth(1).getByTestId('book');
  const opened = page.waitForEvent('popup');
  await button.click();

  const tab = await opened;
  await expect(button).toHaveText('Link unavailable');
  await expect(button).toBeDisabled();
  await expect.poll(() => tab.isClosed()).toBe(true);
  await expect(button).toBeFocused();
});

test('says that there are no flights and offers to change the search', async ({ page }) => {
  await page.goto(address('/results', { to: 'EZE' }));

  await expect(page.getByTestId('notice-text')).toHaveText(
    'No flights found for these dates. Try nearby dates or a different airport.',
  );
  await page.getByTestId('notice-action').click();
  await expect(page.getByTestId('airport-to')).toHaveValue(/\(EZE\)$/);
});

test('opens the form in place of a shared address with a mistake', async ({ page }) => {
  await page.goto('/');
  const change = { depart: toIso(day(-3)), currency: 'XYZ' };
  await page.goto(address('/results', change));

  await expect(page.getByTestId('search-notice')).toBeFocused();
  await expect(page.getByTestId('search-notice')).toContainText(
    'Some details of this search need another look. Check the marked fields.',
  );
  await expectOpened(page, address('/', change));
  await expect(page.getByTestId('depart')).toHaveAccessibleDescription(
    'Choose a date between today and 330 days from today.',
  );
  await expect(page.getByTestId('airport-from')).toHaveValue('Bogota (BOG)');

  await page.goBack();
  await expectOpened(page, '/');
});
