import { addDays, compareDays, daysBetween, fromIso, readTypedDate, toIso } from './calendar-date';

const MARCH_10 = { year: 2027, month: 3, day: 10 };

describe('readTypedDate', () => {
  it.each(['10 Mar 2027', '10 mar 2027', '10 MAR 2027', ' 10  Mar  2027 ', '2027-03-10'])(
    'reads "%s"',
    (text) => {
      expect(readTypedDate(text)).toEqual(MARCH_10);
    },
  );

  it.each([
    ['means two different days', '03/04/2027'],
    ['has the full name of the month', '10 March 2027'],
    ['has a year with two digits', '10 Mar 27'],
    ['has an unknown month', '10 Abc 2027'],
    ['has a time', '2027-03-10T00:00'],
    ['is no date', 'tomorrow'],
    ['is empty', ''],
  ])('refuses a text that %s: "%s"', (_reason, text) => {
    expect(readTypedDate(text)).toBeNull();
  });

  it.each(['31 Feb 2027', '29 Feb 2027', '2027-02-30', '2027-13-01', '2027-00-10', '0 Mar 2027'])(
    'refuses "%s", a day that does not exist',
    (text) => {
      expect(readTypedDate(text)).toBeNull();
    },
  );

  it('knows leap years', () => {
    expect(readTypedDate('29 Feb 2028')).toEqual({ year: 2028, month: 2, day: 29 });
  });
});

describe('calendar arithmetic', () => {
  it('adds days over the end of a month and of a year', () => {
    expect(toIso(addDays(MARCH_10, 30))).toBe('2027-04-09');
    expect(toIso(addDays({ year: 2026, month: 12, day: 31 }, 1))).toBe('2027-01-01');
  });

  it('counts whole days over a change of clocks', () => {
    vi.stubEnv('TZ', 'Europe/Madrid');

    expect(daysBetween({ year: 2027, month: 3, day: 27 }, { year: 2027, month: 3, day: 29 })).toBe(
      2,
    );

    vi.unstubAllEnvs();
  });

  it('puts days in order', () => {
    expect(compareDays(MARCH_10, { year: 2027, month: 3, day: 11 })).toBeLessThan(0);
    expect(compareDays(MARCH_10, { year: 2026, month: 12, day: 31 })).toBeGreaterThan(0);
    expect(compareDays(MARCH_10, { ...MARCH_10 })).toBe(0);
  });

  it('writes and reads the form of the API', () => {
    expect(toIso({ year: 2027, month: 1, day: 5 })).toBe('2027-01-05');
    expect(fromIso('2027-01-05')).toEqual({ year: 2027, month: 1, day: 5 });
    expect(fromIso('5 Jan 2027')).toBeNull();
  });
});
