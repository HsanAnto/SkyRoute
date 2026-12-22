/** A day on the calendar with no time and no time zone, so no conversion can move it to another day (R2). */
export interface CalendarDate {
  readonly year: number;
  /** 1 to 12. */
  readonly month: number;
  readonly day: number;
}

export const MONTH_NAMES: readonly string[] = [
  'Jan',
  'Feb',
  'Mar',
  'Apr',
  'May',
  'Jun',
  'Jul',
  'Aug',
  'Sep',
  'Oct',
  'Nov',
  'Dec',
];

const ISO = /^(\d{4})-(\d{2})-(\d{2})$/;
const WORDS = /^(\d{1,2})\s+([a-z]{3})\s+(\d{4})$/i;

/** The day it is on the traveler's own calendar. */
export function localDay(now: Date): CalendarDate {
  return { year: now.getFullYear(), month: now.getMonth() + 1, day: now.getDate() };
}

/** The day it is in UTC. */
export function utcDay(now: Date): CalendarDate {
  return { year: now.getUTCFullYear(), month: now.getUTCMonth() + 1, day: now.getUTCDate() };
}

export function addDays(date: CalendarDate, days: number): CalendarDate {
  return utcDay(new Date(Date.UTC(date.year, date.month - 1, date.day + days)));
}

/** Negative when `a` is before `b`, 0 when they are the same day, positive when it is after. */
export function compareDays(a: CalendarDate, b: CalendarDate): number {
  return a.year - b.year || a.month - b.month || a.day - b.day;
}

/** Whole days from `from` to `to`. */
export function daysBetween(from: CalendarDate, to: CalendarDate): number {
  const start = Date.UTC(from.year, from.month - 1, from.day);
  const end = Date.UTC(to.year, to.month - 1, to.day);
  return Math.round((end - start) / 86_400_000);
}

/** `2027-03-10`, the form of the API and of the address. */
export function toIso(date: CalendarDate): string {
  const month = String(date.month).padStart(2, '0');
  const day = String(date.day).padStart(2, '0');
  return `${String(date.year).padStart(4, '0')}-${month}-${day}`;
}

/** Reads `2027-03-10`; nothing for any other text or a day that does not exist. */
export function fromIso(text: string): CalendarDate | null {
  const parts = ISO.exec(text);
  return parts ? existing(Number(parts[1]), Number(parts[2]), Number(parts[3])) : null;
}

/**
 * Reads a date typed by the traveler: only "10 Mar 2027" (any case) or "2027-03-10". A text like "03/04/2027" means
 * different days in different countries, so it is never guessed (R2, M41).
 */
export function readTypedDate(text: string): CalendarDate | null {
  const typed = text.trim();
  const parts = WORDS.exec(typed);
  if (!parts) {
    return fromIso(typed);
  }
  const month = MONTH_NAMES.findIndex((name) => name.toLowerCase() === parts[2].toLowerCase()) + 1;
  return existing(Number(parts[3]), month, Number(parts[1]));
}

function existing(year: number, month: number, day: number): CalendarDate | null {
  const real = utcDay(new Date(Date.UTC(year, month - 1, day)));
  return real.year === year && real.month === month && real.day === day ? real : null;
}
