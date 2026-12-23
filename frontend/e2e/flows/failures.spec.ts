import { aProblem, aResult } from '../../src/testing/answers';
import { address, cards, expectOpened, heading } from '../support/pages';
import { expect, test } from '../support/test';

// The failures of the API are answered by the test, so the stack stays whole for the other tests.

const AIRPORTS = /^\/api\/v1\/airports$/;
const SEARCHES = /^\/api\/v1\/searches$/;
const LINK = /^\/api\/v1\/offers\/[^/]+\/booking-link$/;
const NOT_REACHED = 'We could not reach any flight site right now. Try again in a minute.';

test('accepts a typed code when suggestions fail', async ({ page, api }) => {
  await api.answer(AIRPORTS, {
    status: 503,
    schema: 'Problem',
    body: aProblem(503, '/problems/service-unavailable'),
  });
  await page.goto('/');
  const from = page.getByTestId('airport-from');
  await from.pressSequentially('bog');
  await expect(
    page.getByText('Airport suggestions unavailable. Type the 3-letter code.'),
  ).toBeVisible();

  await page.keyboard.press('Tab');
  await expect(from).toHaveValue('BOG');
  await expect(page.getByText('Choose an airport from the list.')).toHaveCount(0);
});

for (const { name, status, type } of [
  { name: 'no provider answers', status: 503, type: '/problems/no-provider-available' },
  { name: 'the gateway stops waiting', status: 504, type: '/problems/gateway-timeout' },
]) {
  test(`offers to try again when ${name}`, async ({ page, api }) => {
    await api.answer(SEARCHES, { status, schema: 'Problem', body: aProblem(status, type) });
    await page.goto(address('/results'));

    const alert = page.getByRole('alert');
    await expect(alert).toContainText(NOT_REACHED);
    await expect(alert).toContainText(/Reference: [0-9a-f-]{36}/);
    expect(api.failing).toHaveLength(1);
    await page.getByRole('button', { name: 'Try again' }).click();
    await expect(heading(page)).toBeFocused();
    await expect.poll(() => api.failing.length).toBe(2);
  });
}

test('offers to try again when nothing listens', async ({ page, api }) => {
  await api.cut(SEARCHES);
  await page.goto(address('/results'));

  await expect(page.getByRole('alert')).toContainText(NOT_REACHED);
});

test('says after 2 s that it still waits, and ends after 15 s', async ({ page, api }) => {
  await api.keepWaiting(SEARCHES);
  await page.goto(address('/results'));

  await expect(page.getByTestId('still-waiting')).toBeVisible();
  await expect(page.getByRole('alert')).toContainText(NOT_REACHED, { timeout: 17_000 });
  expect(api.failing).toHaveLength(1);
});

test('says that flight sites are paused', async ({ page, api }) => {
  await api.answer(SEARCHES, {
    status: 200,
    schema: 'SearchResult',
    body: aResult([], 'SKIPPED_QUOTA'),
  });
  await page.goto(address('/results'));

  await expect(page.getByTestId('notice-text')).toHaveText(
    'Flight sites are paused to protect free usage limits. Try again tomorrow.',
  );
});

test('opens the form with the field the API refused, until it is changed', async ({
  page,
  api,
}) => {
  await api.answer(SEARCHES, {
    status: 400,
    schema: 'Problem',
    body: aProblem(400, '/problems/validation', ['destination']),
  });
  await page.goto(address('/results'));

  await expect(page.getByTestId('search-notice')).toBeFocused();
  await expect(page.getByTestId('airport-to')).toHaveValue('Madrid (MAD)');
  await expect(page.getByTestId('airport-to')).toHaveAccessibleDescription(
    'Choose an airport from the list.',
  );
  await expectOpened(page, address('/'));

  await page.reload();
  await expect(page.getByTestId('airport-to')).toHaveValue('Madrid (MAD)');
  await expect(page.getByTestId('search-notice')).toHaveCount(0);

  await api.giveBack();
  await page.getByRole('button', { name: 'Search flights' }).click();
  await expect(cards(page)).toHaveCount(2);
});

for (const { name, status, type, text } of [
  {
    name: 'booking links are paused',
    status: 503,
    type: '/problems/provider-paused',
    text: 'Booking links are paused to protect free usage limits. Try again tomorrow.',
  },
  {
    name: 'the offer has expired',
    status: 410,
    type: '/problems/offer-expired',
    text: 'This offer has expired. Search again to see current prices.',
  },
  {
    name: 'the link cannot be read',
    status: 503,
    type: '/problems/provider-unavailable',
    text: 'We could not get the link. Try again in a moment.',
  },
]) {
  test(`closes the waiting tab and says why when ${name}`, async ({ page, api }) => {
    await api.answer(LINK, { status, schema: 'Problem', body: aProblem(status, type) });
    await page.goto(address('/results'));
    const card = cards(page).first();
    const opened = page.waitForEvent('popup');
    await card.getByTestId('book').click();

    const tab = await opened;
    await expect(card.getByRole('alert')).toContainText(text);
    await expect(card.getByRole('alert')).toContainText(/Reference: [0-9a-f-]{36}/);
    await expect.poll(() => tab.isClosed()).toBe(true);
  });
}
