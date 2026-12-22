import { render, screen, waitFor } from '@testing-library/angular';
import userEvent from '@testing-library/user-event';
import { anOffer, aProblem, CORRELATION_ID, LINK } from '../../../testing/answers';
import { GATEWAY, provideTestApi, testApi } from '../../../testing/api';
import { FakeBookings } from '../../../testing/bookings';
import { fakeTab, stubWindowOpen } from '../../../testing/fake-tab';
import { Offer } from '../../shared/search/search.model';
import { BookingLinkService, BookingState } from '../booking-link.service';
import { BookingAction } from './booking-action';

const READY_NAME = 'Book on Ignav, opens in a new tab';

describe('BookingAction', () => {
  let bookings: FakeBookings;

  beforeEach(() => (bookings = new FakeBookings()));
  afterEach(() => vi.restoreAllMocks());

  async function show(offer: Offer, state: BookingState = { kind: 'ready' }) {
    bookings.state.set(state);
    const searchAgain = vi.fn<() => void>();
    const user = userEvent.setup();
    await render(BookingAction, {
      inputs: { offer },
      on: { searchAgain },
      providers: [{ provide: BookingLinkService, useValue: bookings }],
    });
    return { user, searchAgain };
  }
  const button = () => screen.getByTestId('book');

  it('is a link in a new tab, without our address, when the offer has one', async () => {
    await show(anOffer({ bookingLink: LINK }));

    const link = screen.getByRole('link', { name: READY_NAME });
    expect(link).toHaveAttribute('href', LINK);
    expect(link).toHaveAttribute('target', '_blank');
    expect(link).toHaveAttribute('rel', 'noopener noreferrer');
    expect(screen.queryByTestId('book')).toBeNull();
  });

  it.each([
    ['neither a link nor one on request', { bookingLinkOnRequest: false }],
    ['a link that is not https', { bookingLinkOnRequest: false, bookingLink: 'http://x.example' }],
  ])('says "Link unavailable" for %s, and a press does nothing', async (_case, change) => {
    const { user } = await show(anOffer(change));

    expect(button()).toHaveAccessibleName('Link unavailable');
    expect(button()).toHaveAttribute('aria-disabled', 'true');
    await user.click(button());
    expect(bookings.booked).toEqual([]);
  });

  it('asks for the link with a press', async () => {
    const { user } = await show(anOffer());

    await user.click(screen.getByRole('button', { name: READY_NAME }));

    expect(bookings.booked).toEqual(['offer-1']);
  });

  it('says that it is getting the link, and a press meanwhile does nothing', async () => {
    const { user } = await show(anOffer(), { kind: 'looking-up' });

    expect(button()).toHaveAccessibleName('Getting your link...');
    expect(button()).toHaveAttribute('aria-disabled', 'true');
    await user.click(button());
    expect(bookings.booked).toEqual([]);
  });

  it.each<[string, BookingState, string]>([
    [
      'paused links',
      { kind: 'problem', reason: 'paused', correlationId: CORRELATION_ID },
      'Booking links are paused to protect free usage limits. Try again tomorrow.',
    ],
    [
      'a failure',
      { kind: 'problem', reason: 'failed', correlationId: CORRELATION_ID },
      'We could not get the link. Try again in a moment.',
    ],
  ])('shows the reason and the reference after %s, and can be pressed again', async (...row) => {
    const [, state, message] = row;
    const { user } = await show(anOffer(), state);

    expect(screen.getByRole('alert')).toHaveTextContent(message);
    expect(screen.getByRole('alert')).toHaveTextContent(`Reference: ${CORRELATION_ID}`);
    expect(screen.queryByTestId('notice-action')).toBeNull();
    await user.click(screen.getByRole('button', { name: READY_NAME }));
    expect(bookings.booked).toHaveLength(1);
  });

  it('offers a new search for an expired offer, and only that', async () => {
    const { user, searchAgain } = await show(anOffer(), {
      kind: 'expired',
      correlationId: CORRELATION_ID,
    });

    expect(screen.getByRole('alert')).toHaveTextContent(
      'This offer has expired. Search again to see current prices.',
    );
    await user.click(button());
    expect(bookings.booked).toEqual([]);
    await user.click(screen.getByRole('button', { name: 'Search again' }));
    expect(searchAgain).toHaveBeenCalledOnce();
  });

  it('shows and announces a link that arrived without its tab', async () => {
    await show(anOffer(), { kind: 'link-shown', link: LINK });

    const link = screen.getByRole('link', { name: 'Open Ignav, opens in a new tab' });
    expect(link).toHaveAttribute('href', LINK);
    expect(link).toHaveAttribute('rel', 'noopener noreferrer');
    await waitFor(() =>
      expect(screen.getByTestId('live-region')).toHaveTextContent('Your link is ready.'),
    );
    expect(screen.getByRole('button', { name: READY_NAME })).toBeEnabled();
  });

  it('keeps the focus on the button through a lookup whose tab closes', async () => {
    const tab = fakeTab();
    stubWindowOpen(tab);
    const user = userEvent.setup();
    await render(BookingAction, { inputs: { offer: anOffer() }, providers: provideTestApi() });

    await user.click(button());
    expect(button()).toHaveAccessibleName('Getting your link...');
    expect(button()).toHaveFocus();
    testApi()
      .expectOne(`${GATEWAY}/api/v1/offers/offer-1/booking-link`)
      .flush(aProblem(410, '/problems/offer-expired'), { status: 410, statusText: 'Gone' });

    expect(await screen.findByRole('alert')).toBeVisible();
    expect(tab.close).toHaveBeenCalledOnce();
    expect(button()).toHaveFocus();
    expect(button()).toHaveAttribute('aria-disabled', 'true');
  });
});
