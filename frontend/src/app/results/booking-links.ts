import { Offer } from '../shared/search/search.model';

const MAX_LINK_LENGTH = 2048;

/** The characters `search-service` uses in an offer ID (NFR9.8). */
const OFFER_ID = /^[A-Za-z0-9_-]{1,512}$/;

/**
 * The one check of every address of a provider (R7, NFR9.9): `https`, a host, no user name or password, at most 2048
 * characters. Anything else counts as no link.
 */
export function acceptedLink(text: unknown): string | null {
  if (typeof text !== 'string' || text.length > MAX_LINK_LENGTH) {
    return null;
  }
  try {
    const url = new URL(text);
    const accepted =
      url.protocol === 'https:' && url.hostname !== '' && !url.username && !url.password;
    return accepted ? url.href : null;
  } catch {
    return null;
  }
}

/** The address of the link call, or nothing when the ID does not have the allowed form: then no call is made. */
export function bookingLinkPath(offerId: string): string | null {
  return OFFER_ID.test(offerId) ? `/api/v1/offers/${offerId}/booking-link` : null;
}

/** What the booking button of an offer does (WF6). */
export type BookingWay =
  | { readonly kind: 'link'; readonly link: string }
  | { readonly kind: 'on-request' }
  | { readonly kind: 'none' };

export function bookingWay(offer: Offer): BookingWay {
  const link = acceptedLink(offer.bookingLink);
  if (link) {
    return { kind: 'link', link };
  }
  return offer.bookingLinkOnRequest === true && bookingLinkPath(offer.offerId)
    ? { kind: 'on-request' }
    : { kind: 'none' };
}
