import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { airlinesText, dayMark, stopsText } from '../../shared/format/formats';
import { SrDurationPipe, SrTimePipe } from '../../shared/format/pipes';
import { Slice } from '../../shared/search/search.model';

/** One way of a trip: airlines, local times, day mark, duration and stops. */
@Component({
  selector: 'sr-slice-row',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [SrDurationPipe, SrTimePipe],
  template: `
    <span class="airline" data-testid="slice-airline">{{ airlines() }}</span>&ngsp;
    <span data-testid="slice-times">
      <strong>{{ first().departure | srTime }}</strong> {{ slice().origin }}
      <span aria-hidden="true">-></span>&ngsp;<span class="sr-only">to</span>&ngsp;
      <strong>{{ last().arrival | srTime }}</strong> {{ slice().destination }}
      @if (day(); as mark) {
        <span aria-hidden="true">{{ mark.text }}</span>&ngsp;<span class="sr-only">{{
          mark.spoken
        }}</span>
      }
    </span>
    <span class="more" data-testid="slice-more">
      {{ slice().durationMinutes | srDuration }}, {{ stops() }}
    </span>
  `,
  styles: `
    :host {
      display: grid;
      grid-template-columns: minmax(0, 1fr);
      gap: 0.25rem 1rem;
      font: var(--mat-sys-body-large);
      font-variant-numeric: tabular-nums;
      overflow-wrap: anywhere;
    }
    .more {
      color: var(--mat-sys-on-surface-variant);
    }
    @media (min-width: 600px) {
      :host {
        grid-template-columns: minmax(0, 2fr) minmax(0, 3fr);
      }
      .more {
        grid-column: 2;
      }
    }
  `,
})
export class SliceRow {
  readonly slice = input.required<Slice>();

  protected readonly first = computed(() => this.slice().segments[0]);
  protected readonly last = computed(() => this.slice().segments[this.slice().segments.length - 1]);
  protected readonly airlines = computed(() => airlinesText(this.slice()));
  protected readonly stops = computed(() => stopsText(this.slice()));
  protected readonly day = computed(() => dayMark(this.first().departure, this.last().arrival));
}
