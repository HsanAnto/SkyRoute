import { signal } from '@angular/core';
import { BookingLinkService, BookingState } from '../app/results/booking-link.service';
import { Offer } from '../app/shared/search/search.model';

/** Shows the state the test sets, and notes each press. */
export class FakeBookings implements Pick<BookingLinkService, 'stateOf' | 'book' | 'clear'> {
  readonly state = signal<BookingState>({ kind: 'ready' });
  readonly booked: string[] = [];
  cleared = 0;

  stateOf(): BookingState {
    return this.state();
  }

  book(offer: Offer): void {
    this.booked.push(offer.offerId);
  }

  clear(): void {
    this.cleared += 1;
  }
}
