import { render, screen } from '@testing-library/angular';
import userEvent from '@testing-library/user-event';
import { Subject } from 'rxjs';
import { ApiClient, ApiError, ApiResponse } from '../core/api-client';
import { Offer, SearchRequest, SearchResult } from './search.model';
import { SkeletonCheckPage, TODAY } from './skeleton-check-page';

const ID_OK = '7f3c2a10-5b4e-4d2f-9a61-0c8e5d3b2e21';
const ID_FAILED = '0b1e8d4c-2a6f-4c3e-8f7a-5d9b1c2e3f40';

function offer(id: string, amount: string): Offer {
  return {
    offerId: id,
    provider: 'IGNAV',
    itineraryKey: `${id}@2027-01-20T15:35`,
    price: { amount, currency: 'USD' },
    bookingType: 'REDIRECT',
    slices: [
      {
        origin: 'BOG',
        destination: 'MAD',
        durationMinutes: 645,
        stops: 0,
        segments: [
          {
            carrier: 'IB',
            flightNumber: 'IB6586',
            origin: 'BOG',
            destination: 'MAD',
            departure: '2027-01-20T15:35',
            arrival: '2027-01-21T08:20',
          },
        ],
      },
    ],
  };
}

const TWO_OFFERS: ApiResponse<SearchResult> = {
  correlationId: ID_OK,
  body: {
    searchId: 's-1',
    status: 'COMPLETE',
    offers: [offer('stub_ign-001', '1000.00'), offer('stub_ign-002', '1150.50')],
  },
};

describe('SkeletonCheckPage', () => {
  let calls: { path: string; body: SearchRequest; answer: Subject<ApiResponse<SearchResult>> }[];

  async function renderPage() {
    calls = [];
    const api = {
      post: (path: string, body: SearchRequest) => {
        const answer = new Subject<ApiResponse<SearchResult>>();
        calls.push({ path, body, answer });
        return answer.asObservable();
      },
    };
    const result = await render(SkeletonCheckPage, {
      providers: [
        { provide: ApiClient, useValue: api },
        { provide: TODAY, useValue: () => new Date(2027, 0, 5) },
      ],
    });
    return { ...result, user: userEvent.setup() };
  }

  function button(): HTMLElement {
    return screen.getByRole('button', { name: 'Search flights' });
  }

  it('starts idle with nothing announced', async () => {
    await renderPage();

    expect(button()).toBeEnabled();
    expect(screen.getByRole('status')).toHaveTextContent('');
    expect(screen.queryByRole('list')).not.toBeInTheDocument();
  });

  it('sends the fixed stub search: BOG to MAD, today plus 30 days, 1 adult, economy, USD', async () => {
    const { user } = await renderPage();

    await user.click(button());

    expect(calls).toHaveLength(1);
    expect(calls[0].path).toBe('/api/v1/searches');
    expect(calls[0].body).toEqual({
      origin: 'BOG',
      destination: 'MAD',
      departureDate: '2027-02-04',
      passengers: { adults: 1 },
      cabin: 'ECONOMY',
      currency: 'USD',
    });
  });

  it('goes from idle to searching to results with the count and the correlation ID', async () => {
    const { user, fixture } = await renderPage();

    await user.click(button());
    expect(screen.getByRole('status')).toHaveTextContent('Searching');
    expect(button()).toBeDisabled();

    calls[0].answer.next(TWO_OFFERS);
    calls[0].answer.complete();
    fixture.detectChanges();

    expect(screen.getByRole('status')).toHaveTextContent('2 stub offers received.');
    expect(screen.getByRole('status')).toHaveTextContent(`Correlation ID: ${ID_OK}`);
    const items = screen.getAllByTestId('offer-item');
    expect(items).toHaveLength(2);
    expect(items[0]).toHaveTextContent('STUB');
    expect(items[0]).toHaveTextContent('BOG');
    expect(items[0]).toHaveTextContent('MAD');
    expect(items[0]).toHaveTextContent('USD 1,000.00');
    expect(items[1]).toHaveTextContent('USD 1,150.50');
    expect(button()).toBeEnabled();
  });

  it.each([
    ['a 503 Problem', new ApiError('problem', 503, ID_FAILED, '/problems/no-provider-available')],
    ['a 504 Problem', new ApiError('problem', 504, ID_FAILED, '/problems/upstream-timeout')],
    ['a network error', new ApiError('network', null, ID_FAILED)],
    ['the 10 s abort', new ApiError('timeout', null, ID_FAILED)],
  ])(
    'fails on %s with the error text, an icon with a label and the correlation ID',
    async (_name, error) => {
      const { user, fixture } = await renderPage();

      await user.click(button());
      calls[0].answer.error(error);
      fixture.detectChanges();

      const alert = screen.getByRole('alert');
      expect(alert).toHaveTextContent(
        `The search service did not answer. Correlation ID: ${ID_FAILED}.`,
      );
      expect(screen.getByRole('img', { name: 'Error' })).toBeInTheDocument();
      expect(screen.queryByRole('list')).not.toBeInTheDocument();
      expect(button()).toBeEnabled();
    },
  );

  it('a new press clears the previous result first', async () => {
    const { user, fixture } = await renderPage();
    await user.click(button());
    calls[0].answer.next(TWO_OFFERS);
    calls[0].answer.complete();
    fixture.detectChanges();
    expect(screen.getAllByTestId('offer-item')).toHaveLength(2);

    await user.click(button());

    expect(screen.queryByTestId('offer-item')).not.toBeInTheDocument();
    expect(screen.getByRole('status')).toHaveTextContent('Searching');
    expect(screen.getByRole('status')).not.toHaveTextContent(ID_OK);
  });

  it('a new press after a failure clears the error', async () => {
    const { user, fixture } = await renderPage();
    await user.click(button());
    calls[0].answer.error(new ApiError('network', null, ID_FAILED));
    fixture.detectChanges();

    await user.click(button());

    expect(screen.getByRole('alert')).toHaveTextContent('');
    expect(screen.getByRole('status')).toHaveTextContent('Searching');
  });

  it('announces a single offer in the singular', async () => {
    const { user, fixture } = await renderPage();
    await user.click(button());

    calls[0].answer.next({
      ...TWO_OFFERS,
      body: { ...TWO_OFFERS.body, offers: [offer('stub_1', '5.5')] },
    });
    fixture.detectChanges();

    expect(screen.getByRole('status')).toHaveTextContent('1 stub offer received.');
    expect(screen.getByTestId('offer-price')).toHaveTextContent('USD 5.50');
  });
});
