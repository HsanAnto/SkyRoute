import { render, screen, within } from '@testing-library/angular';
import userEvent from '@testing-library/user-event';
import {
  anOffer,
  aSegment,
  aSlice,
  aSliceBack,
  offers as someOffers,
} from '../../../testing/answers';
import { FakeBookings } from '../../../testing/bookings';
import { Offer } from '../../shared/search/search.model';
import { BookingLinkService } from '../booking-link.service';
import { OfferList } from './offer-list';

describe('OfferList', () => {
  async function show(offers: readonly Offer[], travelers = 1) {
    const user = userEvent.setup();
    let shown = 20;
    const view = await render(OfferList, {
      inputs: { offers, shown, travelers },
      providers: [{ provide: BookingLinkService, useValue: new FakeBookings() }],
      on: {
        morePressed: () => {
          shown += 20;
          view.fixture.componentRef.setInput('shown', shown);
        },
      },
    });
    return { user, view };
  }
  const card = () => screen.getByRole('article');
  const texts = (testId: string) =>
    screen
      .getAllByTestId(testId)
      .map((element) => element.textContent?.replace(/\s+/g, ' ').trim());

  it('shows a one-way offer in one line of times and names it in its h3', async () => {
    await show([anOffer()]);

    expect(card()).toHaveAccessibleName('Iberia, 15:35 to 07:45 next day, nonstop, USD 1,250.00');
    expect(within(card()).getByRole('heading', { level: 3 })).toBeInTheDocument();
    expect(texts('slice')).toEqual([
      'Iberia 15:35 BOG -> to 07:45 MAD +1 next day 10h 10m, Nonstop',
    ]);
    expect(screen.getByTestId('price')).toHaveTextContent(/^USD 1,250.00$/);
    expect(screen.getByTestId('price-total')).toHaveTextContent('total, 1 traveler');
    expect(screen.queryByTestId('sandbox')).toBeNull();
  });

  it('shows both ways of a round trip and names both', async () => {
    await show([anOffer({ slices: [aSlice(), aSliceBack()] })], 3);

    expect(texts('slice')).toHaveLength(2);
    expect(texts('slice')[1]).toBe('Iberia 12:30 MAD -> to 16:05 BOG 10h 35m, Nonstop');
    expect(card()).toHaveAccessibleName(
      'Iberia, 15:35 to 07:45 next day, nonstop, return Iberia, 12:30 to 16:05, nonstop, USD 1,250.00',
    );
    expect(screen.getByTestId('price-total')).toHaveTextContent('total, 3 travelers');
  });

  it('joins the airlines, shows a code without a name, and names the stops', async () => {
    const first = aSegment({ destination: 'LIS', arrival: '2027-03-11T02:00' });
    const second = aSegment({
      carrier: 'AV',
      carrierName: undefined,
      origin: 'LIS',
      departure: '2027-03-11T04:00',
      arrival: '2027-03-12T07:45',
    });
    await show([anOffer({ slices: [aSlice({ stops: 1, segments: [first, second] })] })]);

    expect(texts('slice')).toEqual([
      'Iberia + AV 15:35 BOG -> to 07:45 MAD +2 2 days later 10h 10m, 1 stop (LIS)',
    ]);
  });

  it('marks a converted price as approximate, and reads the word in full', async () => {
    await show([
      anOffer({ price: { amount: '1149.90', currency: 'EUR' }, approximatePrice: true }),
    ]);

    expect(screen.getByText('approx.')).toHaveAttribute('aria-hidden', 'true');
    expect(texts('price')).toEqual(['EUR 1,149.90 approx. approximately']);
    expect(card()).toHaveAccessibleName(/EUR 1,149.90 approximately$/);
  });

  it('labels an offer of a test mode as "Sandbox"', async () => {
    await show([anOffer({ sandbox: true })]);

    expect(screen.getByTestId('sandbox')).toHaveTextContent('Sandbox');
  });

  it('shows the names of airlines as plain text', async () => {
    const segment = aSegment({ carrierName: '<img src=x onerror=alert(1)>' });
    await show([anOffer({ slices: [aSlice({ segments: [segment] })] })]);

    expect(screen.getByTestId('slice-airline')).toHaveTextContent('<img src=x onerror=alert(1)>');
    expect(document.querySelector('img')).toBeNull();
  });

  it('has no "Show more" with exactly 20 offers', async () => {
    await show(someOffers(20));

    expect(screen.getAllByRole('article')).toHaveLength(20);
    expect(screen.queryByTestId('show-more')).toBeNull();
  });

  it('adds the last card of 21, moves the focus to it and removes the button', async () => {
    const { user } = await show(someOffers(21));

    await user.click(screen.getByRole('button', { name: 'Show more (20 of 21 shown)' }));

    const cards = screen.getAllByRole('article');
    expect(cards).toHaveLength(21);
    expect(cards[20]).toHaveFocus();
    expect(screen.queryByTestId('show-more')).toBeNull();
  });

  it('keeps only the shown cards of 200 in the page, in the order received', async () => {
    const { user } = await show(someOffers(200));
    const before = screen.getAllByRole('article');
    expect(before).toHaveLength(20);

    await user.click(screen.getByRole('button', { name: 'Show more (20 of 200 shown)' }));

    const after = screen.getAllByRole('article');
    expect(after).toHaveLength(40);
    expect(after.slice(0, 20)).toEqual(before);
    expect(after[20]).toHaveFocus();
    expect(texts('price')[39]).toBe('USD 539.00');
    expect(screen.getByRole('button', { name: 'Show more (40 of 200 shown)' })).toBeVisible();
  });
});
