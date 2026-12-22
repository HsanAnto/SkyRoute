import { addDays, toIso } from './calendar-date';
import {
  departureDays,
  departureProblem,
  passengerProblem,
  passengerStep,
  readAirportCode,
  returnProblem,
} from './search-rules';
import { Passengers } from './search.model';

const NOON = new Date('2027-01-05T12:00:00Z');

function people(adults: number, children: number, infants: number): Passengers {
  return { adults, children, infants };
}

describe('R1 airport codes', () => {
  it('reads three letters in any case', () => {
    expect(readAirportCode('bog')).toBe('BOG');
    expect(readAirportCode(' Mad ')).toBe('MAD');
  });

  it.each(['', 'BO', 'BOGO', 'B0G', 'Bogota (BOG)'])('refuses "%s"', (text) => {
    expect(readAirportCode(text)).toBeNull();
  });
});

describe('R2 departure', () => {
  afterEach(() => vi.unstubAllEnvs());

  it('accepts today and the day 330 days ahead, and refuses one day more on each side', () => {
    vi.stubEnv('TZ', 'UTC');
    const { first, last } = departureDays(NOON);

    expect(toIso(first)).toBe('2027-01-05');
    expect(toIso(last)).toBe('2027-12-01');
    expect(departureProblem(first, NOON)).toBeNull();
    expect(departureProblem(last, NOON)).toBeNull();
    expect(departureProblem(addDays(first, -1), NOON)).toBe('date-out-of-range');
    expect(departureProblem(addDays(last, 1), NOON)).toBe('date-out-of-range');
  });

  it('ends with the UTC day for a traveler who is already in tomorrow', () => {
    vi.stubEnv('TZ', 'Pacific/Auckland');
    // 5 January, 12:00 UTC, is 6 January, 01:00 in Auckland.
    const { first, last } = departureDays(NOON);

    expect(toIso(first)).toBe('2027-01-06');
    expect(toIso(last)).toBe('2027-12-01');
  });

  it('ends with the own day for a traveler who is still in yesterday', () => {
    vi.stubEnv('TZ', 'America/Bogota');
    // 5 January, 03:00 UTC, is 4 January, 22:00 in Bogota.
    const { first, last } = departureDays(new Date('2027-01-05T03:00:00Z'));

    expect(toIso(first)).toBe('2027-01-04');
    expect(toIso(last)).toBe('2027-11-30');
  });

  it('is required', () => {
    expect(departureProblem(null, NOON)).toBe('no-departure');
  });
});

describe('R2 return', () => {
  const depart = { year: 2027, month: 3, day: 10 };

  it('accepts the day of the departure and any later day, with no last day of its own', () => {
    expect(returnProblem(depart, depart)).toBeNull();
    expect(returnProblem(addDays(depart, 700), depart)).toBeNull();
  });

  it('refuses the day before the departure', () => {
    expect(returnProblem(addDays(depart, -1), depart)).toBe('return-before-departure');
  });

  it('is required, and is not compared with a departure that is missing', () => {
    expect(returnProblem(null, depart)).toBe('no-return');
    expect(returnProblem(depart, null)).toBeNull();
  });
});

describe('R3 passengers', () => {
  it.each([
    ['one adult', people(1, 0, 0), null],
    ['nine in total', people(4, 1, 4), null],
    ['no adult', people(0, 2, 0), 'no-adult'],
    ['ten in total', people(4, 2, 4), 'too-many'],
    ['as many infants as adults', people(2, 0, 2), null],
    ['one infant more than adults', people(2, 0, 3), 'infant-without-adult'],
  ])('%s', (_case, passengers, problem) => {
    expect(passengerProblem(passengers)).toBe(problem);
  });

  it('gives the next counts of a step that is possible', () => {
    expect(passengerStep(people(1, 0, 0), 'adults', 1)).toEqual({
      next: people(2, 0, 0),
      problem: null,
    });
  });

  it('names the rule that blocks a step', () => {
    expect(passengerStep(people(1, 0, 0), 'adults', -1)).toEqual({
      next: null,
      problem: 'no-adult',
    });
    expect(passengerStep(people(9, 0, 0), 'children', 1)).toEqual({
      next: null,
      problem: 'too-many',
    });
    expect(passengerStep(people(2, 0, 2), 'adults', -1)).toEqual({
      next: null,
      problem: 'infant-without-adult',
    });
  });

  it('stops at zero children with nothing to explain', () => {
    expect(passengerStep(people(1, 0, 0), 'children', -1)).toEqual({ next: null, problem: null });
  });
});
