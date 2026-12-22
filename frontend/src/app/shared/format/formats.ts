import { CalendarDate, daysBetween, fromIso, MONTH_NAMES } from '../search/calendar-date';
import { Money, Passengers, Slice } from '../search/search.model';

// Fixed English formats (design-system-mapping.md, section 4): the output never depends on the browser.

/** `10 Mar 2027`. */
export function formatDate(date: CalendarDate): string {
  return `${formatShortDate(date)} ${date.year}`;
}

/** `10 Mar`. */
export function formatShortDate(date: CalendarDate): string {
  return `${date.day} ${MONTH_NAMES[date.month - 1]}`;
}

/** The time of a local date-time as written, with no time zone conversion: `2027-03-10T15:35` gives `15:35`. */
export function formatTime(localDateTime: string): string {
  return localDateTime.slice(11, 16);
}

/** `610` gives `10h 10m`, `45` gives `45m` and `600` gives `10h`. */
export function formatDuration(minutes: number): string {
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  if (hours === 0) {
    return `${rest}m`;
  }
  return rest === 0 ? `${hours}h` : `${hours}h ${rest}m`;
}

const DECIMAL = /^(-?)(\d+)(?:\.(\d{1,2}))?$/;

/** Currencies whose amounts are shown without decimals. */
const NO_DECIMALS: ReadonlySet<string> = new Set(['COP']);

/**
 * `USD 1,250.00` or `COP 4,980,000`, made from the decimal text, so no floating-point number is ever involved. A COP
 * amount with a fraction other than zero shows it, so nothing is cut off. A text that is not a decimal is shown as
 * received.
 */
export function formatMoney(money: Money): string {
  const parts = DECIMAL.exec(money.amount);
  if (!parts) {
    return `${money.currency} ${money.amount}`;
  }
  const [, sign, whole, fraction = ''] = parts;
  const grouped = whole.replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  const cents = fraction.padEnd(2, '0');
  const decimals = NO_DECIMALS.has(money.currency) && cents === '00' ? '' : `.${cents}`;
  return `${money.currency} ${sign}${grouped}${decimals}`;
}

export interface DayMark {
  /** `+1`, `-1`. */
  readonly text: string;
  /** What a screen reader says: `next day`. */
  readonly spoken: string;
}

/** The calendar days between two local date-times; nothing when both are on the same day. */
export function dayMark(departure: string, arrival: string): DayMark | null {
  const from = fromIso(departure.slice(0, 10));
  const to = fromIso(arrival.slice(0, 10));
  const days = from && to ? daysBetween(from, to) : 0;
  if (days === 0) {
    return null;
  }
  if (days > 0) {
    return { text: `+${days}`, spoken: days === 1 ? 'next day' : `${days} days later` };
  }
  return { text: String(days), spoken: days === -1 ? 'previous day' : `${-days} days earlier` };
}

/** `Nonstop`, `1 stop (LIS)` or `2 stops (LIS, CDG)`. */
export function stopsText(slice: Slice): string {
  if (slice.stops === 0) {
    return 'Nonstop';
  }
  const places = slice.segments.slice(0, -1).map((segment) => segment.destination);
  const count = slice.stops === 1 ? '1 stop' : `${slice.stops} stops`;
  return places.length > 0 ? `${count} (${places.join(', ')})` : count;
}

/** The airlines of a slice in order, each once: its name, or its code when there is no name. */
export function airlinesText(slice: Slice): string {
  const names = slice.segments.map((segment) => segment.carrierName?.trim() || segment.carrier);
  return [...new Set(names)].join(' + ');
}

/** `1 traveler`, `3 travelers`. */
export function travelersText(count: number): string {
  return count === 1 ? '1 traveler' : `${count} travelers`;
}

/** `2 adults, 1 child, 1 infant`; kinds with nobody are left out. */
export function passengersText(passengers: Passengers): string {
  const parts = [passengers.adults === 1 ? '1 adult' : `${passengers.adults} adults`];
  if (passengers.children > 0) {
    parts.push(passengers.children === 1 ? '1 child' : `${passengers.children} children`);
  }
  if (passengers.infants > 0) {
    parts.push(passengers.infants === 1 ? '1 infant' : `${passengers.infants} infants`);
  }
  return parts.join(', ');
}

const PROVIDER_NAMES: ReadonlyMap<string, string> = new Map([['IGNAV', 'Ignav']]);

/** The name travelers know; a provider with no known name shows its code. */
export function providerName(code: string): string {
  return PROVIDER_NAMES.get(code) ?? code;
}
