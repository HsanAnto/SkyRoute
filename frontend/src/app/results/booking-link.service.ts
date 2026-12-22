import { inject, Injectable, signal } from '@angular/core';
import { catchError, map, Observable, of } from 'rxjs';
import { ApiClient, ApiError, ApiResponse } from '../core/api-client';
import { providerName } from '../shared/format/formats';
import { Offer } from '../shared/search/search.model';
import { acceptedLink, bookingLinkPath } from './booking-links';
import { WaitingTabs } from './waiting-tab';

type LinkOutcome =
  | { readonly kind: 'link'; readonly link: string }
  | { readonly kind: 'none' }
  | { readonly kind: 'expired'; readonly correlationId: string | null }
  | { readonly kind: 'paused'; readonly correlationId: string | null }
  | { readonly kind: 'failed'; readonly correlationId: string | null };

/** What the booking button of a card shows (functional-spec.md, Booking button of a card). */
export type BookingState =
  | { readonly kind: 'ready' }
  | { readonly kind: 'looking-up' }
  | { readonly kind: 'link-shown'; readonly link: string }
  | { readonly kind: 'unavailable' }
  | { readonly kind: 'expired'; readonly correlationId: string | null }
  | {
      readonly kind: 'problem';
      readonly reason: 'paused' | 'failed';
      readonly correlationId: string | null;
    };

const READY: BookingState = { kind: 'ready' };

/**
 * `POST /offers/{offerId}/booking-link` (WF6). The service owns each lookup and its waiting tab, so both end normally
 * when the card or the page is gone. One press makes one request, and nothing is repeated by itself.
 */
@Injectable({ providedIn: 'root' })
export class BookingLinkService {
  private readonly api = inject(ApiClient);
  private readonly tabs = inject(WaitingTabs);
  private readonly states = signal<ReadonlyMap<string, BookingState>>(new Map());

  stateOf(offerId: string): BookingState {
    return this.states().get(offerId) ?? READY;
  }

  /** Called inside the press, so the browser lets the tab open. A second press while one runs does nothing. */
  book(offer: Offer): void {
    if (this.stateOf(offer.offerId).kind === 'looking-up') {
      return;
    }
    const path = bookingLinkPath(offer.offerId);
    if (!path) {
      this.show(offer.offerId, { kind: 'unavailable' });
      return;
    }
    const tab = this.tabs.open(providerName(offer.provider));
    const lookingUp: BookingState = { kind: 'looking-up' };
    this.show(offer.offerId, lookingUp);

    this.lookUp(path).subscribe((outcome) => {
      let next: BookingState;
      if (outcome.kind === 'link') {
        next = tab.goTo(outcome.link) ? READY : { kind: 'link-shown', link: outcome.link };
      } else {
        tab.close();
        next = afterNoLink(outcome);
      }
      // After `clear` the card of this lookup is gone, or belongs to a newer search: it shows nothing.
      if (this.states().get(offer.offerId) === lookingUp) {
        this.show(offer.offerId, next);
      }
    });
  }

  /** A new search has new cards. Lookups that still run end by themselves, with their tabs. */
  clear(): void {
    this.states.set(new Map());
  }

  private show(offerId: string, state: BookingState): void {
    this.states.update((states) => new Map(states).set(offerId, state));
  }

  private lookUp(path: string): Observable<LinkOutcome> {
    return this.api.post<unknown>(path, null).pipe(
      map(toOutcome),
      catchError((error: unknown) => of(toFailure(error))),
    );
  }
}

function toOutcome({ body, correlationId }: ApiResponse<unknown>): LinkOutcome {
  const { available, bookingLink } = body as { available?: unknown; bookingLink?: unknown };
  if (available === false) {
    return { kind: 'none' };
  }
  if (available !== true || typeof bookingLink !== 'string') {
    return { kind: 'failed', correlationId };
  }
  const link = acceptedLink(bookingLink);
  return link ? { kind: 'link', link } : { kind: 'none' };
}

function toFailure(error: unknown): LinkOutcome {
  if (!(error instanceof ApiError)) {
    return { kind: 'failed', correlationId: null };
  }
  const { status, problemType, correlationId } = error;
  if (status === 410 || status === 404) {
    return { kind: 'expired', correlationId };
  }
  return status === 503 && problemType === '/problems/provider-paused'
    ? { kind: 'paused', correlationId }
    : { kind: 'failed', correlationId };
}

function afterNoLink(outcome: Exclude<LinkOutcome, { kind: 'link' }>): BookingState {
  switch (outcome.kind) {
    case 'none':
      return { kind: 'unavailable' };
    case 'expired':
      return { kind: 'expired', correlationId: outcome.correlationId };
    case 'paused':
    case 'failed':
      return { kind: 'problem', reason: outcome.kind, correlationId: outcome.correlationId };
  }
}
