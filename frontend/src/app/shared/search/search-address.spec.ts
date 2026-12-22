import { convertToParamMap } from '@angular/router';
import { readAddress, toAddress } from './search-address';
import { Search, toRequest } from './search.model';

const NOW = new Date(2027, 0, 5, 12);

const SEARCH: Search = {
  from: 'BOG',
  to: 'MAD',
  depart: { year: 2027, month: 3, day: 10 },
  return: { year: 2027, month: 3, day: 24 },
  passengers: { adults: 2, children: 1, infants: 1 },
  cabin: 'PREMIUM_ECONOMY',
  currency: 'EUR',
};

const GOOD: Record<string, string | string[]> = toAddress(SEARCH);

function read(params: Record<string, string | string[]>) {
  return readAddress(convertToParamMap(params), NOW);
}

function without(name: string): Record<string, string | string[]> {
  const params = { ...GOOD };
  delete params[name];
  return params;
}

describe('search address (R4)', () => {
  it('goes from a search to the address and back', () => {
    expect(GOOD).toEqual({
      from: 'BOG',
      to: 'MAD',
      depart: '2027-03-10',
      return: '2027-03-24',
      adults: '2',
      children: '1',
      infants: '1',
      cabin: 'PREMIUM_ECONOMY',
      currency: 'EUR',
    });
    expect(read(GOOD)).toMatchObject({ empty: false, search: SEARCH, problems: {} });
  });

  it('is one way without a return, in both directions', () => {
    const oneWay = { ...SEARCH, return: null };

    expect(toAddress(oneWay)).not.toHaveProperty('return');
    const reading = read(toAddress(oneWay));
    expect(reading.search).toEqual(oneWay);
    expect(reading.draft.roundTrip).toBe(false);
  });

  it('starts with a round trip, today, one adult, Economy and USD when it holds no search', () => {
    expect(read({ utm: 'x' })).toEqual({
      empty: true,
      search: null,
      problems: {},
      draft: {
        roundTrip: true,
        from: null,
        to: null,
        depart: { year: 2027, month: 1, day: 5 },
        return: null,
        passengers: { adults: 1, children: 0, infants: 0 },
        cabin: 'ECONOMY',
        currency: 'USD',
      },
    });
  });

  it('reads airport codes in any case and ignores unknown parameters', () => {
    const reading = read({ ...GOOD, from: 'bog', to: 'Mad', offer: 'x' });
    expect(reading.search).toEqual(SEARCH);
  });

  it('counts missing children and infants as none', () => {
    const params = without('children');
    delete params['infants'];
    expect(read(params).search?.passengers).toEqual({ adults: 2, children: 0, infants: 0 });
  });

  it.each([
    ['from', undefined, 'from', 'airport'],
    ['from', 'BOGO', 'from', 'airport'],
    ['to', '<b>', 'to', 'airport'],
    ['to', 'BOG', 'to', 'same-airport'],
    ['depart', undefined, 'depart', 'no-departure'],
    ['depart', '10 Mar 2027', 'depart', 'unreadable-date'],
    ['depart', '2027-02-30', 'depart', 'unreadable-date'],
    ['depart', '2027-01-04', 'depart', 'date-out-of-range'],
    ['depart', '2027-12-02', 'depart', 'date-out-of-range'],
    ['return', '', 'return', 'no-return'],
    ['return', '2027-03-09', 'return', 'return-before-departure'],
    ['adults', undefined, 'passengers', 'usual-value'],
    ['adults', '0', 'passengers', 'usual-value'],
    ['adults', '1.5', 'passengers', 'usual-value'],
    ['adults', '9', 'passengers', 'usual-value'],
    ['infants', '3', 'passengers', 'usual-value'],
    ['children', '-1', 'passengers', 'usual-value'],
    ['cabin', 'economy', 'cabin', 'usual-value'],
    ['currency', 'GBP', 'currency', 'usual-value'],
    ['currency', 'USD'.repeat(5000), 'currency', 'usual-value'],
  ])('with %s = %s has the problem %s: %s', (name, value, field, problem) => {
    const reading = read(value === undefined ? without(name) : { ...GOOD, [name]: value });

    expect(reading.search).toBeNull();
    expect(reading.problems).toEqual({ [field]: problem });
  });

  it.each(Object.keys(GOOD))('refuses %s when it is given twice', (name) => {
    const reading = read({ ...GOOD, [name]: [String(GOOD[name]), String(GOOD[name])] });

    expect(reading.search).toBeNull();
    expect(Object.keys(reading.problems)).toHaveLength(1);
  });

  it('keeps the valid values and drops the wrong ones', () => {
    const { draft } = read({ ...GOOD, depart: '2020-01-01', cabin: 'BED', adults: '12' });

    expect(draft).toEqual({
      roundTrip: true,
      from: 'BOG',
      to: 'MAD',
      depart: null,
      return: SEARCH.return,
      passengers: { adults: 1, children: 0, infants: 0 },
      cabin: 'ECONOMY',
      currency: 'EUR',
    });
  });

  it('gives the body of the request field by field, with no return for one way', () => {
    expect(toRequest(SEARCH)).toEqual({
      origin: 'BOG',
      destination: 'MAD',
      departureDate: '2027-03-10',
      returnDate: '2027-03-24',
      passengers: { adults: 2, children: 1, infants: 1 },
      cabin: 'PREMIUM_ECONOMY',
      currency: 'EUR',
    });
    expect(toRequest({ ...SEARCH, return: null })).not.toHaveProperty('returnDate');
  });
});
