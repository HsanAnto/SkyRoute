import { TestBed } from '@angular/core/testing';
import { Slice } from '../search/search.model';
import {
  airlinesText,
  dayMark,
  formatDuration,
  formatMoney,
  passengersText,
  providerName,
  stopsText,
  travelersText,
} from './formats';
import { SrDatePipe, SrDurationPipe, SrMoneyPipe, SrTimePipe } from './pipes';
import { TODAY } from './today';

function slice(
  stops: number,
  ...segments: [carrier: string, name: string | undefined, to: string][]
): Slice {
  return {
    origin: 'BOG',
    destination: 'MAD',
    durationMinutes: 600,
    stops,
    segments: segments.map(([carrier, carrierName, destination]) => ({
      carrier,
      carrierName,
      flightNumber: `${carrier}1`,
      origin: 'BOG',
      destination,
      departure: '2027-03-10T15:35',
      arrival: '2027-03-11T07:45',
    })),
  };
}

describe('money', () => {
  it.each([
    ['1250.00', 'USD', 'USD 1,250.00'],
    ['1149.9', 'EUR', 'EUR 1,149.90'],
    ['7', 'USD', 'USD 7.00'],
    ['4980000', 'COP', 'COP 4,980,000'],
    ['4980000.00', 'COP', 'COP 4,980,000'],
    ['4980000.50', 'COP', 'COP 4,980,000.50'],
    ['-12.5', 'USD', 'USD -12.50'],
  ])('shows %s %s as %s', (amount, currency, text) => {
    expect(formatMoney({ amount, currency })).toBe(text);
  });

  it('keeps every digit of an amount that no floating-point number can hold', () => {
    expect(formatMoney({ amount: '90071992547409931.07', currency: 'USD' })).toBe(
      'USD 90,071,992,547,409,931.07',
    );
  });

  it('shows a text that is no decimal as received', () => {
    expect(formatMoney({ amount: '1e3', currency: 'USD' })).toBe('USD 1e3');
  });
});

describe('duration', () => {
  it.each([
    [610, '10h 10m'],
    [45, '45m'],
    [600, '10h'],
    [1505, '25h 5m'],
  ])('shows %i minutes as %s', (minutes, text) => {
    expect(formatDuration(minutes)).toBe(text);
  });
});

describe('day mark', () => {
  it.each([
    ['2027-03-11T07:45', '+1', 'next day'],
    ['2027-03-12T00:05', '+2', '2 days later'],
    ['2027-03-09T23:00', '-1', 'previous day'],
    ['2027-03-08T23:00', '-2', '2 days earlier'],
  ])('for an arrival at %s is %s, read "%s"', (arrival, text, spoken) => {
    expect(dayMark('2027-03-10T15:35', arrival)).toEqual({ text, spoken });
  });

  it('is absent on the same day, however long the flight', () => {
    expect(dayMark('2027-03-10T00:05', '2027-03-10T23:55')).toBeNull();
  });
});

describe('stops and airlines', () => {
  it('names the airports where the slice stops', () => {
    expect(stopsText(slice(0, ['IB', 'Iberia', 'MAD']))).toBe('Nonstop');
    expect(stopsText(slice(1, ['TP', 'TAP', 'LIS'], ['TP', 'TAP', 'MAD']))).toBe('1 stop (LIS)');
    expect(
      stopsText(slice(2, ['AF', 'Air France', 'CDG'], ['AF', 'x', 'LIS'], ['IB', 'x', 'MAD'])),
    ).toBe('2 stops (CDG, LIS)');
  });

  it('counts a stop of a single flight, whose airport is not known', () => {
    expect(stopsText(slice(1, ['IB', 'Iberia', 'MAD']))).toBe('1 stop');
  });

  it('joins different airlines once each, with the code of one that has no name', () => {
    expect(airlinesText(slice(0, ['IB', 'Iberia', 'MAD']))).toBe('Iberia');
    expect(
      airlinesText(
        slice(2, ['IB', 'Iberia', 'LIS'], ['AV', undefined, 'CDG'], ['IB', 'Iberia', 'MAD']),
      ),
    ).toBe('Iberia + AV');
  });
});

describe('people and providers', () => {
  it('uses the singular for one', () => {
    expect(travelersText(1)).toBe('1 traveler');
    expect(travelersText(3)).toBe('3 travelers');
    expect(passengersText({ adults: 1, children: 1, infants: 1 })).toBe(
      '1 adult, 1 child, 1 infant',
    );
  });

  it('uses the plural for more, and leaves out a kind with nobody', () => {
    expect(passengersText({ adults: 2, children: 0, infants: 2 })).toBe('2 adults, 2 infants');
    expect(passengersText({ adults: 2, children: 3, infants: 0 })).toBe('2 adults, 3 children');
  });

  it('shows the name of a provider, or its code when there is none', () => {
    expect(providerName('IGNAV')).toBe('Ignav');
    expect(providerName('NEWCOMER')).toBe('NEWCOMER');
  });
});

describe('pipes', () => {
  it('give the fixed formats', () => {
    const date = { year: 2027, month: 3, day: 5 };

    expect(new SrDatePipe().transform(date)).toBe('5 Mar 2027');
    expect(new SrDatePipe().transform(date, 'short')).toBe('5 Mar');
    expect(new SrTimePipe().transform('2027-03-10T15:35')).toBe('15:35');
    expect(new SrDurationPipe().transform(610)).toBe('10h 10m');
    expect(new SrMoneyPipe().transform({ amount: '1', currency: 'USD' })).toBe('USD 1.00');
  });

  it('show the time as written, whatever the time zone of the browser', () => {
    vi.stubEnv('TZ', 'Asia/Tokyo');
    expect(new SrTimePipe().transform('2027-03-10T15:35')).toBe('15:35');
    vi.unstubAllEnvs();
  });
});

describe('TODAY', () => {
  it('gives the real time when nothing replaces it', () => {
    const before = Date.now();
    const now = TestBed.inject(TODAY)().getTime();

    expect(now).toBeGreaterThanOrEqual(before);
    expect(now).toBeLessThanOrEqual(Date.now());
  });
});
