import { fromIso } from '../shared/search/calendar-date';
import { Money, Offer, Segment, Slice } from '../shared/search/search.model';

// An answer is checked before use: an offer without the parts a card needs is left out (performance-design.md,
// Failures).

type Unknown<T> = Partial<Record<keyof T, unknown>> | null | undefined;

const DECIMAL = /^-?\d+(\.\d{1,2})?$/;
const LOCAL_TIME = /^\d{4}-\d{2}-\d{2}T([01]\d|2[0-3]):[0-5]\d(:[0-5]\d)?$/;

export function isOffer(value: unknown): value is Offer {
  const offer = value as Unknown<Offer>;
  return (
    isText(offer?.offerId) &&
    isText(offer.provider) &&
    isMoney(offer.price) &&
    typeof offer.approximatePrice === 'boolean' &&
    Array.isArray(offer.slices) &&
    (offer.slices.length === 1 || offer.slices.length === 2) &&
    offer.slices.every(isSlice)
  );
}

function isMoney(value: unknown): value is Money {
  const money = value as Unknown<Money>;
  return isText(money?.amount) && DECIMAL.test(money.amount) && isText(money.currency);
}

function isSlice(value: unknown): value is Slice {
  const slice = value as Unknown<Slice>;
  return (
    isText(slice?.origin) &&
    isText(slice.destination) &&
    isCount(slice.durationMinutes) &&
    isCount(slice.stops) &&
    Array.isArray(slice.segments) &&
    slice.segments.length > 0 &&
    slice.segments.every(isSegment)
  );
}

function isSegment(value: unknown): value is Segment {
  const segment = value as Unknown<Segment>;
  return (
    isText(segment?.carrier) &&
    (segment.carrierName === undefined || typeof segment.carrierName === 'string') &&
    isText(segment.destination) &&
    isLocalTime(segment.departure) &&
    isLocalTime(segment.arrival)
  );
}

function isText(value: unknown): value is string {
  return typeof value === 'string' && value !== '';
}

function isCount(value: unknown): value is number {
  return Number.isInteger(value) && (value as number) >= 0;
}

function isLocalTime(value: unknown): value is string {
  return isText(value) && LOCAL_TIME.test(value) && fromIso(value.slice(0, 10)) !== null;
}
