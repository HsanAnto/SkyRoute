import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { travelersText } from '../../shared/format/formats';
import { SrMoneyPipe } from '../../shared/format/pipes';
import { Money } from '../../shared/search/search.model';

/** The price of the whole group; a converted one is marked as approximate (US2.5). */
@Component({
  selector: 'sr-price-block',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [SrMoneyPipe],
  template: `
    <p class="price" data-testid="price">
      {{ price() | srMoney }}
      @if (approximate()) {
        <span class="approximate" aria-hidden="true">approx.</span>&ngsp;<span class="sr-only"
          >approximately</span
        >
      }
    </p>
    <p class="total" data-testid="price-total">total, {{ people() }}</p>
  `,
  styles: `
    p {
      margin: 0;
    }
    .price {
      font: var(--mat-sys-title-large);
      font-variant-numeric: tabular-nums;
      overflow-wrap: anywhere;
    }
    .approximate,
    .total {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-medium);
    }
  `,
})
export class PriceBlock {
  readonly price = input.required<Money>();
  readonly approximate = input.required<boolean>();
  readonly travelers = input.required<number>();

  protected readonly people = computed(() => travelersText(this.travelers()));
}
