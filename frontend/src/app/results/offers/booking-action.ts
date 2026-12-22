import { ChangeDetectionStrategy, Component, computed, inject, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { providerName } from '../../shared/format/formats';
import { Icon } from '../../shared/icon/icon';
import { LiveRegion } from '../../shared/live-region/live-region';
import { Notice } from '../../shared/notice/notice';
import { SEARCH_AGAIN } from '../../shared/page-messages';
import { Offer } from '../../shared/search/search.model';
import { BookingLinkService, BookingState } from '../booking-link.service';
import { bookingWay } from '../booking-links';

const LINKS_PAUSED = 'Booking links are paused to protect free usage limits. Try again tomorrow.'; // M36
const EXPIRED = 'This offer has expired. Search again to see current prices.'; // M37
const NO_LINK = 'We could not get the link. Try again in a moment.'; // M38
const LINK_READY = 'Your link is ready.'; // M39

interface Message {
  readonly text: string;
  readonly action?: string;
  readonly reference: string | null;
}

/**
 * "Book on Ignav" (WF6): a link when the offer has one, otherwise a press that asks for it. The state lives in
 * `BookingLinkService`, so a lookup goes on when this card is gone. A button that cannot be used keeps the focus: it
 * is still where the traveler was when the waiting tab closes.
 */
@Component({
  selector: 'sr-booking-action',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon, LiveRegion, MatButtonModule, Notice],
  template: `
    @if (link(); as address) {
      <a
        matButton="filled"
        target="_blank"
        rel="noopener noreferrer"
        data-testid="book-link"
        [attr.aria-label]="bookLabel()"
        [href]="address"
      >
        Book on {{ provider() }}
        <sr-icon matButtonIcon iconPositionEnd name="open-in-new" />
      </a>
    } @else {
      <button
        matButton="filled"
        type="button"
        disabledInteractive
        data-testid="book"
        [attr.aria-label]="label() === 'book' ? bookLabel() : null"
        [disabled]="!usable()"
        (click)="press()"
      >
        @switch (label()) {
          @case ('looking-up') {
            Getting your link...
          }
          @case ('unavailable') {
            Link unavailable
          }
          @default {
            Book on {{ provider() }}
          }
        }
        @if (label() === 'book') {
          <sr-icon matButtonIcon iconPositionEnd name="open-in-new" />
        }
      </button>
    }
    @if (message(); as shown) {
      <sr-notice
        kind="error"
        alert
        data-testid="book-problem"
        [text]="shown.text"
        [action]="shown.action"
        [reference]="shown.reference"
        (acted)="searchAgain.emit()"
      />
    }
    @if (receivedLink(); as address) {
      <sr-notice kind="info" data-testid="book-ready" [text]="linkReady">
        <a
          target="_blank"
          rel="noopener noreferrer"
          data-testid="book-ready-link"
          [attr.aria-label]="'Open ' + provider() + newTab"
          [href]="address"
        >
          Open {{ provider() }}
        </a>
      </sr-notice>
    }
    @if (state().kind !== 'ready') {
      <sr-live-region [text]="receivedLink() ? linkReady : ''" />
    }
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
      align-items: stretch;
      text-align: start;
    }
    a[matButton],
    button {
      min-height: 2.75rem;
    }
    button sr-icon,
    a[matButton] sr-icon {
      margin-inline: 0.5rem -0.25rem;
    }
    sr-notice a {
      padding: 0.75rem 0;
    }
  `,
})
export class BookingAction {
  readonly offer = input.required<Offer>();
  readonly searchAgain = output();

  private readonly bookings = inject(BookingLinkService);
  protected readonly linkReady = LINK_READY;
  protected readonly provider = computed(() => providerName(this.offer().provider));
  /** Says what the drawing in the button shows: a new tab. */
  protected readonly newTab = ', opens in a new tab';
  protected readonly bookLabel = computed(() => `Book on ${this.provider()}${this.newTab}`);
  private readonly way = computed(() => bookingWay(this.offer()));
  protected readonly state = computed<BookingState>(() =>
    this.bookings.stateOf(this.offer().offerId),
  );

  protected readonly link = computed(() => {
    const way = this.way();
    return way.kind === 'link' ? way.link : null;
  });
  protected readonly receivedLink = computed(() => {
    const state = this.state();
    return state.kind === 'link-shown' ? state.link : null;
  });
  protected readonly label = computed(() => {
    const { kind } = this.state();
    if (this.way().kind === 'none' || kind === 'unavailable') {
      return 'unavailable';
    }
    return kind === 'looking-up' ? 'looking-up' : 'book';
  });
  protected readonly usable = computed(
    () => this.label() === 'book' && this.state().kind !== 'expired',
  );
  protected readonly message = computed<Message | null>(() => {
    const state = this.state();
    switch (state.kind) {
      case 'expired':
        return { text: EXPIRED, action: SEARCH_AGAIN, reference: state.correlationId };
      case 'problem':
        return {
          text: state.reason === 'paused' ? LINKS_PAUSED : NO_LINK,
          reference: state.correlationId,
        };
      case 'ready':
      case 'looking-up':
      case 'link-shown':
      case 'unavailable':
        return null;
    }
  });

  protected press(): void {
    if (this.usable()) {
      this.bookings.book(this.offer());
    }
  }
}
