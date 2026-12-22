import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import {
  aProblem,
  aResult,
  aSegment,
  aSlice,
  anOffer,
  CORRELATION_ID,
} from '../../testing/answers';
import { GATEWAY, provideTestApi, testApi } from '../../testing/api';
import { API_TIMEOUT_MS } from '../core/api-client';
import { Search } from '../shared/search/search.model';
import { SearchOutcome, SearchService } from './search.service';

const URL = `${GATEWAY}/api/v1/searches`;
const SEARCH: Search = {
  from: 'BOG',
  to: 'MAD',
  depart: { year: 2027, month: 3, day: 10 },
  return: null,
  passengers: { adults: 1, children: 0, infants: 0 },
  cabin: 'ECONOMY',
  currency: 'USD',
};

describe('SearchService', () => {
  let http: HttpTestingController;
  let outcomes: SearchOutcome[];

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: provideTestApi() });
    http = testApi();
    outcomes = [];
  });
  afterEach(() => {
    http.verify();
    vi.useRealTimers();
  });

  function start() {
    return TestBed.inject(SearchService)
      .search(SEARCH)
      .subscribe((outcome) => outcomes.push(outcome));
  }

  function answer(body: unknown, status = 200): SearchOutcome {
    start();
    http.expectOne(URL).flush(body as object, {
      status,
      statusText: 'x',
      headers: { 'X-Correlation-Id': CORRELATION_ID },
    });
    return outcomes[0];
  }

  it('sends the search and gives the offers in the order received', () => {
    const offers = [anOffer({ offerId: 'b' }), anOffer({ offerId: 'a' })];
    start();

    const request = http.expectOne(URL);
    expect(request.request.body).toEqual({
      origin: 'BOG',
      destination: 'MAD',
      departureDate: '2027-03-10',
      passengers: { adults: 1, children: 0, infants: 0 },
      cabin: 'ECONOMY',
      currency: 'USD',
    });
    request.flush(aResult(offers));
    expect(outcomes).toEqual([{ kind: 'offers', offers }]);
  });

  it('tells no flights from every site being paused', () => {
    expect(answer(aResult([]))).toEqual({ kind: 'no-flights' });
    outcomes = [];
    expect(answer(aResult([], 'SKIPPED_QUOTA'))).toEqual({ kind: 'paused' });
    outcomes = [];
    const mixed = {
      ...aResult([]),
      providers: [
        { provider: 'IGNAV', status: 'SKIPPED_QUOTA' },
        { provider: 'SERPAPI', status: 'ERROR' },
      ],
    };
    expect(answer(mixed)).toEqual({ kind: 'no-flights' });
  });

  it('names the refused fields as the form knows them, each once', () => {
    const names = ['origin', 'passengers.adults', 'passengers', 'departureDate', 'newField'];

    expect(answer(aProblem(400, '/problems/validation', names), 400)).toEqual({
      kind: 'refused',
      fields: ['from', 'passengers', 'depart'],
      correlationId: CORRELATION_ID,
    });
  });

  it.each([[undefined], [['newField']]])(
    'is refused with no field when the 400 names none it knows (%j)',
    (names) => {
      expect(answer(aProblem(400, '/problems/validation', names), 400)).toEqual({
        kind: 'refused',
        fields: [],
        correlationId: CORRELATION_ID,
      });
    },
  );

  it.each([413, 429, 500, 503, 504])('is not reached after a %i, with its reference', (status) => {
    expect(answer(aProblem(status, '/problems/x'), status)).toEqual({
      kind: 'not-reached',
      correlationId: CORRELATION_ID,
    });
  });

  it.each([
    ['is no object', 'hello'],
    ['has no offers', { providers: [] }],
    ['has no providers', { offers: [] }],
    ['has only offers that cannot be used', aResult([{ offerId: 'x' }, null])],
  ])('is not reached when a 200 %s, with the reference of that answer', (_case, body) => {
    expect(answer(body)).toEqual({ kind: 'not-reached', correlationId: CORRELATION_ID });
  });

  it('leaves out each offer that a card cannot show, and keeps the others', () => {
    const good = anOffer({ offerId: 'good' });
    const bad = [
      { ...anOffer(), offerId: 7 },
      anOffer({ price: { amount: '12.345', currency: 'USD' } }),
      { ...anOffer(), price: { amount: 1250, currency: 'USD' } },
      anOffer({ slices: [] }),
      anOffer({ slices: [aSlice({ segments: [] })] }),
      anOffer({ slices: [aSlice({ durationMinutes: 10.5 })] }),
      anOffer({ slices: [aSlice({ segments: [aSegment({ arrival: '2027-02-30T10:00' })] })] }),
      anOffer({ slices: [aSlice({ segments: [aSegment({ departure: 'soon' })] })] }),
    ];

    expect(answer(aResult([...bad, good]))).toEqual({ kind: 'offers', offers: [good] });
  });

  it('is not reached when there is no network or no answer in 10 s', () => {
    vi.useFakeTimers();
    start();
    http.expectOne(URL).error(new ProgressEvent('error'), { status: 0 });
    start();
    http.expectOne(URL);
    vi.advanceTimersByTime(API_TIMEOUT_MS);

    expect(outcomes.map((outcome) => outcome.kind)).toEqual(['not-reached', 'not-reached']);
    expect(outcomes[1]).toHaveProperty('correlationId', expect.stringMatching(/^[0-9a-f-]{36}$/));
  });

  it('cancels the request when the page stops listening', () => {
    const search = start();
    const request = http.expectOne(URL);

    search.unsubscribe();

    expect(request.cancelled).toBe(true);
    expect(outcomes).toEqual([]);
  });
});
