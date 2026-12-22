import { Component, inject } from '@angular/core';
import { Router } from '@angular/router';
import { screen, waitFor } from '@testing-library/angular';
import { CORRELATION_ID, offers } from '../../../testing/answers';
import { FakeBookings } from '../../../testing/bookings';
import { GOOD_SEARCH, openPage } from '../../../testing/pages';
import { NOW } from '../../../testing/search-form';
import { FakeSearches } from '../../../testing/searches';
import { TODAY } from '../../shared/format/today';
import { BookingLinkService } from '../booking-link.service';
import { SearchOutcome, SearchService } from '../search.service';
import { ResultsPage } from './results-page';

const M7 = 'Still waiting for some sites...';
const M8 = 'No flights found for these dates. Try nearby dates or a different airport.';
const M11 = 'We could not reach any flight site right now. Try again in a minute.';
const M12 = 'Flight sites are paused to protect free usage limits. Try again tomorrow.';

let handedOver: unknown;

@Component({ template: '<h1>Search</h1>' })
class SearchStandIn {
  constructor() {
    handedOver = inject(Router).currentNavigation()?.extras.info;
  }
}

const ROUTES = [
  { path: '', component: SearchStandIn },
  { path: 'results', component: ResultsPage },
];

describe('ResultsPage', () => {
  let searches: FakeSearches;
  let bookings: FakeBookings;

  beforeEach(() => {
    searches = new FakeSearches();
    bookings = new FakeBookings();
    handedOver = undefined;
  });
  afterEach(() => vi.useRealTimers());

  const open = (url = `/results${GOOD_SEARCH}`) =>
    openPage(url, ROUTES, [
      { provide: SearchService, useValue: searches },
      { provide: BookingLinkService, useValue: bookings },
      { provide: TODAY, useValue: () => NOW },
    ]);
  const heading = () => screen.getByRole('heading', { level: 1 });
  const press = (name: string) => screen.getByRole('button', { name });

  it('runs the search in its address once and shows it as the h1', async () => {
    await open();

    expect(heading()).toHaveAccessibleName('BOG to MAD 10 Mar - 24 Mar 1 adult Economy USD');
    expect(searches.asked).toHaveLength(1);
    expect(searches.asked[0].search).toMatchObject({
      from: 'BOG',
      to: 'MAD',
      return: { year: 2027, month: 3, day: 24 },
    });
    expect(screen.getAllByTestId('loading-card')).toHaveLength(3);
    expect(await screen.findByText('Searching flights')).toHaveAttribute('role', 'status');
  });

  it('leaves the return out of the h1 of a one-way search', async () => {
    await open('/results?from=bog&to=mad&depart=2027-03-10&adults=2&cabin=BUSINESS&currency=EUR');

    expect(heading()).toHaveAccessibleName('BOG to MAD 10 Mar 2 adults Business EUR');
  });

  it('says after 2 seconds that it is still waiting, and stops saying it with the answer', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    await open();

    await vi.advanceTimersByTimeAsync(1500);
    expect(screen.queryByTestId('still-waiting')).toBeNull();
    await vi.advanceTimersByTimeAsync(600);
    expect(screen.getByTestId('still-waiting')).toHaveTextContent(M7);

    searches.found(offers(2));
    await waitFor(() => expect(screen.queryByText(M7)).toBeNull());
    await vi.advanceTimersByTimeAsync(5000);
    expect(screen.getByTestId('flight-count')).toHaveTextContent('2 flights');
  });

  it.each([
    [1, '1 flight'],
    [42, '42 flights'],
  ])('shows and announces the count of %i', async (count, text) => {
    await open();

    searches.found(offers(count));

    expect(await screen.findByRole('heading', { level: 2, name: text })).toBeVisible();
    await waitFor(() => expect(screen.getAllByRole('status')[0]).toHaveTextContent(text));
    expect(screen.getByText("Prices can change on the provider's site.")).toBeVisible();
    expect(screen.queryByTestId('loading-card')).toBeNull();
  });

  it('shows 20 cards at a time, with the number of travelers of the search', async () => {
    const { user } = await open(`/results${GOOD_SEARCH.replace('children=0', 'children=2')}`);

    searches.found(offers(42));
    await user.click(await screen.findByRole('button', { name: 'Show more (20 of 42 shown)' }));

    expect(await screen.findAllByTestId('offer-card')).toHaveLength(40);
    expect(screen.getAllByTestId('price-total')[0]).toHaveTextContent('total, 3 travelers');
  });

  it.each<[string, SearchOutcome, string]>([
    ['no flights', { kind: 'no-flights' }, M8],
    ['paused sites', { kind: 'paused' }, M12],
  ])('offers to change the search after %s', async (_case, outcome, message) => {
    const { user, location } = await open();

    searches.answer(outcome);
    expect(await screen.findByTestId('notice-text')).toHaveTextContent(message);
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent(message));
    expect(screen.queryByRole('alert')).toBeNull();

    await user.click(screen.getByTestId('notice-action'));
    await waitFor(() => expect(heading()).toHaveTextContent('Search'));
    expect(location.path()).toBe(`/${GOOD_SEARCH}`);
  });

  it('runs the same search again only when "Try again" is pressed, and moves to the h1', async () => {
    const { user } = await open();

    searches.answer({ kind: 'not-reached', correlationId: CORRELATION_ID });
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent(M11);
    expect(alert).toHaveTextContent(`Reference: ${CORRELATION_ID}`);
    expect(searches.asked).toHaveLength(1);

    await user.click(press('Try again'));
    await waitFor(() => expect(searches.asked).toHaveLength(2));
    expect(searches.asked[1].search).toEqual(searches.asked[0].search);
    expect(heading()).toHaveFocus();
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('shows no reference when there is none', async () => {
    await open();

    searches.answer({ kind: 'not-reached', correlationId: null });

    expect(await screen.findByRole('alert')).not.toHaveTextContent('Reference');
  });

  it('opens the search page in its place after a 400, with what was refused', async () => {
    const { location, router } = await open('/');
    await router.navigateByUrl(`/results${GOOD_SEARCH}`);
    await waitFor(() => expect(searches.asked).toHaveLength(1));

    searches.answer({ kind: 'refused', fields: ['from'], correlationId: CORRELATION_ID });

    await waitFor(() => expect(location.path()).toBe(`/${GOOD_SEARCH}`));
    expect(handedOver).toMatchObject({ fields: ['from'], correlationId: CORRELATION_ID });
    location.back();
    await waitFor(() => expect(location.path()).toBe('/'));
    expect(searches.asked).toHaveLength(1);
  });

  it.each([
    ['is not valid', '?from=BOG&to=BOG&depart=2020-01-01'],
    ['is missing', ''],
  ])('asks nothing and opens the search page when its address %s', async (_case, query) => {
    const { location } = await open(`/results${query}`);

    await waitFor(() => expect(location.path()).toBe(`/${query}`));
    expect(heading()).toHaveTextContent('Search');
    expect(searches.asked).toHaveLength(0);
  });

  it('runs the search again from an expired card, and forgets the states of the old cards', async () => {
    const { user } = await open();
    searches.found(offers(1));
    bookings.state.set({ kind: 'expired', correlationId: CORRELATION_ID });

    await user.click(await screen.findByRole('button', { name: 'Search again' }));

    await waitFor(() => expect(searches.asked).toHaveLength(2));
    expect(bookings.cleared).toBe(2);
    expect(heading()).toHaveFocus();
  });

  it('drops the answer on the way when the traveler leaves', async () => {
    const { user } = await open();

    await user.click(press('Change search'));

    await waitFor(() => expect(heading()).toHaveTextContent('Search'));
    expect(searches.asked[0].dropped).toBe(true);
  });

  it('drops the old answer when another search starts on the page', async () => {
    const { router } = await open();

    await router.navigateByUrl(`/results${GOOD_SEARCH.replace('to=MAD', 'to=LIM')}`);
    await waitFor(() => expect(searches.asked).toHaveLength(2));
    expect(searches.asked[0].dropped).toBe(true);
    searches.asked[0].answer({ kind: 'no-flights' });
    searches.asked[1].answer({ kind: 'offers', offers: offers(3) });

    expect(await screen.findByRole('heading', { name: '3 flights' })).toBeVisible();
    expect(heading()).toHaveAccessibleName(/^BOG to LIM/);
  });

  it('puts the focus on the h1 when it is opened from the search page', async () => {
    const { router } = await open('/');

    await router.navigateByUrl(`/results${GOOD_SEARCH}`);

    await waitFor(() => expect(heading()).toHaveFocus());
  });
});
