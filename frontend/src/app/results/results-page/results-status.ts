import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { LiveRegion } from '../../shared/live-region/live-region';
import { NO_FLIGHTS, PAUSED, ResultsState } from './results-state';

const STILL_WAITING = 'Still waiting for some sites...'; // M7
const PRICES_CHANGE = "Prices can change on the provider's site."; // M34

/** The count over the cards, the message of a slow search, and the polite announcements of the page. */
@Component({
  selector: 'sr-results-status',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [LiveRegion],
  template: `
    @if (count(); as text) {
      <h2 data-testid="flight-count">{{ text }}</h2>
      <p>{{ pricesChange }}</p>
    }
    @if (slow()) {
      <p data-testid="still-waiting">{{ stillWaiting }}</p>
    }
    <sr-live-region [text]="announced()" />
  `,
  styles: `
    h2 {
      margin: 0;
      font: var(--mat-sys-title-medium);
    }
    p {
      margin: 0;
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class ResultsStatus {
  readonly state = input.required<ResultsState>();

  protected readonly stillWaiting = STILL_WAITING;
  protected readonly pricesChange = PRICES_CHANGE;

  protected readonly slow = computed(() => {
    const state = this.state();
    return state.kind === 'searching' && state.slow;
  });
  protected readonly count = computed(() => {
    const state = this.state();
    if (state.kind !== 'offers') {
      return null;
    }
    return state.offers.length === 1 ? '1 flight' : `${state.offers.length} flights`;
  });
  protected readonly announced = computed(() => {
    switch (this.state().kind) {
      case 'searching':
        return this.slow() ? STILL_WAITING : 'Searching flights';
      case 'offers':
        return this.count() ?? '';
      case 'no-flights':
        return NO_FLIGHTS;
      case 'paused':
        return PAUSED;
      case 'not-reached':
        return ''; // The notice itself is an alert.
    }
  });
}
