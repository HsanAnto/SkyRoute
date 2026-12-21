import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  InjectionToken,
  inject,
  signal,
} from '@angular/core';
import { Subscription } from 'rxjs';
import { ApiClient, ApiError } from '../core/api-client';
import { SearchButton } from './search-button';
import { Offer, SearchRequest, SearchResult } from './search.model';
import { CheckState, StatusRegion } from './status-region';
import { StubOfferList } from './stub-offer-list';

/** Today's date; replaceable in tests. */
export const TODAY = new InjectionToken<() => Date>('TODAY', {
  providedIn: 'root',
  factory: () => () => new Date(),
});

const DAYS_AHEAD = 30;

/**
 * S0 skeleton check: sends the fixed stub search through the gateway and shows the offers and the correlation ID of
 * the call, so the owner can find the trace in Jaeger (US1.3). Replaced by the search page S1 in phase 1.
 */
@Component({
  selector: 'app-skeleton-check-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [SearchButton, StatusRegion, StubOfferList],
  template: `
    <h1>Skeleton check</h1>
    <app-search-button [disabled]="state() === 'searching'" (pressed)="search()" />
    <app-status-region
      [state]="state()"
      [count]="offers().length"
      [correlationId]="correlationId()"
    />
    <app-stub-offer-list [offers]="offers()" />
  `,
  styles: `
    h1 {
      font: var(--mat-sys-headline-small);
    }
  `,
})
export class SkeletonCheckPage {
  private readonly api = inject(ApiClient);
  private readonly today = inject(TODAY);
  private subscription: Subscription | null = null;

  protected readonly state = signal<CheckState>('idle');
  protected readonly offers = signal<readonly Offer[]>([]);
  protected readonly correlationId = signal<string | null>(null);

  constructor() {
    inject(DestroyRef).onDestroy(() => this.subscription?.unsubscribe());
  }

  protected search(): void {
    if (this.state() === 'searching') {
      return;
    }
    this.offers.set([]);
    this.correlationId.set(null);
    this.state.set('searching');
    this.subscription = this.api
      .post<SearchResult>('/api/v1/searches', this.fixedRequest())
      .subscribe({
        next: (response) => {
          this.offers.set(response.body.offers ?? []);
          this.correlationId.set(response.correlationId);
          this.state.set('results');
        },
        error: (error: unknown) => {
          this.correlationId.set(error instanceof ApiError ? error.correlationId : null);
          this.state.set('failed');
        },
      });
  }

  /** BOG to MAD, today plus 30 days, 1 adult, economy, USD (BR3.1). */
  private fixedRequest(): SearchRequest {
    const date = this.today();
    const departure = new Date(date.getFullYear(), date.getMonth(), date.getDate() + DAYS_AHEAD);
    return {
      origin: 'BOG',
      destination: 'MAD',
      departureDate: isoDate(departure),
      passengers: { adults: 1 },
      cabin: 'ECONOMY',
      currency: 'USD',
    };
  }
}

function isoDate(date: Date): string {
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${date.getFullYear()}-${month}-${day}`;
}
