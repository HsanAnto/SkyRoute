import contract from '../../../contracts/openapi/public-search.yaml' with { loader: 'text' };
import { toRequest } from '../app/shared/search/search.model';
import {
  aProblem,
  aResult,
  aSlice,
  aSliceBack,
  anOffer,
  BOGOTA,
  LINK,
  MADRID,
  offers,
} from './answers';
import { contractCheck, readYaml } from './contract';

const check = contractCheck(contract);

describe('test data against public-search.yaml', () => {
  it.each([
    ['an airport', 'Airport', BOGOTA],
    ['another airport', 'Airport', MADRID],
    ['a one-way offer', 'Offer', anOffer()],
    [
      'a round trip with a link',
      'Offer',
      anOffer({ slices: [aSlice(), aSliceBack()], bookingLink: LINK }),
    ],
    ['a search with 200 offers', 'SearchResult', aResult(offers(200))],
    ['a paused search', 'SearchResult', aResult([], 'SKIPPED_QUOTA')],
    ['a link', 'BookingLink', { available: true, bookingLink: LINK }],
    ['no link', 'BookingLink', { available: false }],
    ['a refused search', 'Problem', aProblem(400, '/problems/validation', ['cabin'])],
    [
      'a request',
      'SearchRequest',
      toRequest({
        from: 'BOG',
        to: 'MAD',
        depart: { year: 2027, month: 3, day: 10 },
        return: { year: 2027, month: 3, day: 24 },
        passengers: { adults: 2, children: 1, infants: 1 },
        cabin: 'PREMIUM_ECONOMY',
        currency: 'COP',
      }),
    ],
  ])('%s is valid', (_name, schema, value) => {
    expect(check(schema, value)).toEqual([]);
  });

  it('finds what is wrong, at any depth', () => {
    const offer = anOffer({ price: { amount: '12,50', currency: 'USD' }, slices: [] });

    expect(check('SearchResult', aResult([offer]))).toEqual([
      'SearchResult.offers[0].price.amount must match ^-?[0-9]+(\\.[0-9]{1,2})?$',
      'SearchResult.offers[0].slices has the minItems 1',
    ]);
    expect(check('BookingLink', { available: true })).toEqual(['BookingLink needs bookingLink']);
    expect(check('BookingLink', { available: false, bookingLink: LINK })).toEqual([
      'BookingLink.bookingLink must be absent',
    ]);
    expect(check('Airport', { ...BOGOTA, city: undefined, name: 3 })).toContain(
      'Airport.name must be string',
    );
  });

  it('stops at a word or a schema it does not know', () => {
    const odd = contractCheck('components:\n  schemas:\n    Odd: { type: string, newWord: 1 }\n');

    expect(() => odd('Odd', 'x')).toThrow('does not know the word "newWord"');
    expect(() => odd('Absent', 'x')).toThrow('no schema Absent');
    expect(() => readYaml('a: b\n   odd')).toThrow('Not a YAML line');
  });
});
