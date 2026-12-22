import { addDays, CalendarDate, compareDays, localDay, utcDay } from './calendar-date';
import { Passengers } from './search.model';

// Rules R1 to R3 as plain functions, used by the form and by the address, so both always agree.

export const MAX_DAYS_AHEAD = 330;
export const MAX_PASSENGERS = 9;

/** What can be wrong with a field; the texts are in `search-messages.ts`. */
export type FieldProblem =
  | 'airport'
  | 'same-airport'
  | 'no-departure'
  | 'no-return'
  | 'unreadable-date'
  | 'date-out-of-range'
  | 'return-before-departure'
  | PassengerProblem
  | 'usual-value';

export type PassengerProblem = 'no-adult' | 'too-many' | 'infant-without-adult';

const CODE = /^[A-Z]{3}$/i;

/** Three letters in any case give the code in capitals; anything else gives nothing. */
export function readAirportCode(text: string): string | null {
  const typed = text.trim();
  return CODE.test(typed) ? typed.toUpperCase() : null;
}

export interface DayRange {
  readonly first: CalendarDate;
  readonly last: CalendarDate;
}

/**
 * The days a departure can have: from today on the traveler's calendar to 330 days ahead. The last day is the earlier
 * of 330 days after the traveler's date and after the UTC date, so the API never refuses a day the page offers (R2).
 */
export function departureDays(now: Date): DayRange {
  const first = localDay(now);
  const utc = utcDay(now);
  return { first, last: addDays(compareDays(first, utc) < 0 ? first : utc, MAX_DAYS_AHEAD) };
}

export function departureProblem(depart: CalendarDate | null, now: Date): FieldProblem | null {
  if (!depart) {
    return 'no-departure';
  }
  const { first, last } = departureDays(now);
  return compareDays(depart, first) < 0 || compareDays(depart, last) > 0
    ? 'date-out-of-range'
    : null;
}

/** The return of a round trip: required, and on or after the departure when there is one. */
export function returnProblem(
  back: CalendarDate | null,
  depart: CalendarDate | null,
): FieldProblem | null {
  if (!back) {
    return 'no-return';
  }
  return depart && compareDays(back, depart) < 0 ? 'return-before-departure' : null;
}

export function passengerCount(passengers: Passengers): number {
  return passengers.adults + passengers.children + passengers.infants;
}

export function passengerProblem(passengers: Passengers): PassengerProblem | null {
  if (passengers.adults < 1) {
    return 'no-adult';
  }
  if (passengerCount(passengers) > MAX_PASSENGERS) {
    return 'too-many';
  }
  return passengers.infants > passengers.adults ? 'infant-without-adult' : null;
}

export type PassengerKind = keyof Passengers;

export interface PassengerStep {
  /** The counts after the step, or `null` when the step is not possible. */
  readonly next: Passengers | null;
  /** The rule that blocks it. Going under zero children or infants needs no explanation. */
  readonly problem: PassengerProblem | null;
}

/** One press of plus (`1`) or minus (`-1`) in the passenger panel. */
export function passengerStep(
  passengers: Passengers,
  kind: PassengerKind,
  step: 1 | -1,
): PassengerStep {
  const next = { ...passengers, [kind]: passengers[kind] + step };
  if (next[kind] < 0) {
    return { next: null, problem: null };
  }
  const problem = passengerProblem(next);
  return { next: problem ? null : next, problem };
}
