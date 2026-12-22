import { formatDate } from '../../src/app/shared/format/formats';
import { address, cards, day } from '../support/pages';
import { expect, test } from '../support/test';

test('contacts only the frontend, the gateway and the Collector, under the content policy', async ({
  page,
  addresses,
  origin,
  contacted,
}) => {
  const answer = await page.goto('/');
  const policy = await answer?.headerValue('content-security-policy');
  expect(policy).toContain("script-src 'self';");
  expect(policy).toContain(`connect-src 'self' ${new URL(addresses.apiBaseUrl).origin} `);

  // The parts Material places outside the page are used too. Anything the policy blocks fails the test.
  await page.getByRole('button', { name: 'Choose the departure date' }).click();
  await page.getByRole('button', { name: formatDate(day(0)), exact: true }).click();
  await page.getByTestId('cabin').click();
  await page.getByRole('option', { name: 'Business' }).click();
  await expect(page.getByTestId('cabin')).toHaveText('Business');
  await page.goto(address('/results'));
  await expect(cards(page)).toHaveCount(2);

  const known = [origin, addresses.apiBaseUrl, addresses.otlpTracesUrl].map(
    (url) => new URL(url).origin,
  );
  await expect.poll(() => [...contacted].sort()).toEqual([...new Set(known)].sort());
});
