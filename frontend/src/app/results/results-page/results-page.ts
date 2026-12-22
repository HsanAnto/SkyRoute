import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { merge, Subscription, tap, timer } from 'rxjs';
import { TODAY } from '../../shared/format/today';
import { openedFirst } from '../../shared/navigation/opened-first';
import { Notice } from '../../shared/notice/notice';
import { CHANGE_SEARCH, NOT_REACHED, TRY_AGAIN } from '../../shared/page-messages';
import { Refusal } from '../../shared/search/refusal';
import { readAddress, toAddress } from '../../shared/search/search-address';
import { passengerCount } from '../../shared/search/search-rules';
import { Search } from '../../shared/search/search.model';
import { BookingLinkService } from '../booking-link.service';
import { OfferList } from '../offers/offer-list';
import { SearchOutcome, SearchService } from '../search.service';
import { LoadingCards } from './loading-cards';
import { NO_FLIGHTS, PAUSED, ResultsState } from './results-state';
import { ResultsStatus } from './results-status';
import { SearchSummary } from './search-summary';

export const SLOW_AFTER_MS = 2000;
const PAGE_SIZE = 20;

const SEARCHING: ResultsState = { kind: 'searching', slow: false };

/**
 * S2. Runs the search in the page address: once when the page opens, and once for each press of "Try again" or
 * "Search again". A newer search, or leaving the page, drops the one still running (WF4). An address that is not a
 * complete search opens the search page in its place (WF3).
 */
@Component({
  selector: 'sr-results-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [LoadingCards, Notice, OfferList, ResultsStatus, SearchSummary],
  template: `
    @if (search(); as current) {
      <sr-search-summary [search]="current" (changePressed)="changeSearch(current)" />
      <sr-results-status [state]="state()" />
      @switch (state().kind) {
        @case ('searching') {
          <sr-loading-cards />
        }
        @case ('offers') {
          <sr-offer-list
            [offers]="offers()"
            [shown]="shown()"
            [travelers]="travelers(current)"
            (morePressed)="showMore()"
            (searchAgain)="searchAgain()"
          />
        }
        @case ('no-flights') {
          <sr-notice
            kind="info"
            [text]="noFlights"
            [action]="change"
            (acted)="changeSearch(current)"
          />
        }
        @case ('paused') {
          <sr-notice
            kind="info"
            [text]="paused"
            [action]="change"
            (acted)="changeSearch(current)"
          />
        }
        @case ('not-reached') {
          <sr-notice
            kind="error"
            alert
            [text]="notReached"
            [action]="tryAgain"
            [reference]="reference()"
            (acted)="searchAgain()"
          />
        }
      }
    }
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: 1rem;
    }
  `,
})
export class ResultsPage {
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly today = inject(TODAY);
  private readonly searches = inject(SearchService);
  private readonly booking = inject(BookingLinkService);
  private readonly summary = viewChild(SearchSummary);

  private readonly params = toSignal(this.route.queryParamMap, { requireSync: true });
  protected readonly search = computed(() => readAddress(this.params(), this.today()).search);
  private readonly presses = signal(0);
  protected readonly state = signal<ResultsState>(SEARCHING);
  /** The answer is kept once, as received; `shown` says how many of its cards are in the page. */
  protected readonly offers = computed(() => {
    const state = this.state();
    return state.kind === 'offers' ? state.offers : [];
  });
  protected readonly shown = signal(PAGE_SIZE);
  protected readonly reference = computed(() => {
    const state = this.state();
    return state.kind === 'not-reached' ? state.correlationId : null;
  });

  protected readonly noFlights = NO_FLIGHTS;
  protected readonly paused = PAUSED;
  protected readonly notReached = NOT_REACHED;
  protected readonly change = CHANGE_SEARCH;
  protected readonly tryAgain = TRY_AGAIN;

  constructor() {
    if (!openedFirst()) {
      afterNextRender(() => this.summary()?.focus());
    }
    effect((onCleanup) => {
      const search = this.search();
      this.presses();
      if (!search) {
        this.openSearchPage();
        return;
      }
      const running = untracked(() => this.run(search));
      onCleanup(() => running.unsubscribe());
    });
  }

  protected changeSearch(search: Search): void {
    void this.router.navigate(['/'], { queryParams: toAddress(search) });
  }

  protected travelers(search: Search): number {
    return passengerCount(search.passengers);
  }

  protected showMore(): void {
    this.shown.update((count) => count + PAGE_SIZE);
  }

  protected searchAgain(): void {
    this.presses.update((count) => count + 1);
    this.summary()?.focus();
  }

  private run(search: Search): Subscription {
    this.booking.clear();
    this.state.set(SEARCHING);
    this.shown.set(PAGE_SIZE);
    const slow = timer(SLOW_AFTER_MS).pipe(
      tap(() =>
        this.state.update((state) =>
          state.kind === 'searching' ? { kind: 'searching', slow: true } : state,
        ),
      ),
    );
    const answer = this.searches.search(search).pipe(tap((outcome) => this.show(outcome)));
    return merge(slow, answer).subscribe();
  }

  private show(outcome: SearchOutcome): void {
    if (outcome.kind === 'refused') {
      this.openSearchPage(new Refusal(outcome.fields, outcome.correlationId));
    } else {
      this.state.set(outcome);
    }
  }

  /** In place of this page, with the same address, so Back does not return to an address that cannot be shown. */
  private openSearchPage(refusal?: Refusal): void {
    const { queryParams } = this.route.snapshot;
    void this.router.navigate(['/'], { queryParams, replaceUrl: true, info: refusal });
  }
}
