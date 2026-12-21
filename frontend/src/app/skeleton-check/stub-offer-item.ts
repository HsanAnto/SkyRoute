import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { formatMoney } from './money';
import { Offer } from './search.model';

/** One stub offer: the "STUB" label, the route and the price. */
@Component({
  selector: 'app-stub-offer-item',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <span class="stub-label" data-testid="stub-label">STUB</span>
    <span class="route" data-testid="offer-route"
      >{{ route().origin }} <span aria-hidden="true">-&gt;</span
      ><span class="visually-hidden">to</span> {{ route().destination }}</span
    >
    <span class="price" data-testid="offer-price">{{ price() }}</span>
  `,
  styles: `
    :host {
      display: flex;
      gap: 1rem;
      align-items: baseline;
    }
    .stub-label {
      font: var(--mat-sys-label-large);
      padding: 0 0.5rem;
      border: 1px solid var(--mat-sys-outline);
      border-radius: 0.25rem;
    }
    .visually-hidden {
      position: absolute;
      width: 1px;
      height: 1px;
      overflow: hidden;
      clip-path: inset(50%);
      white-space: nowrap;
    }
  `,
})
export class StubOfferItem {
  readonly offer = input.required<Offer>();

  protected readonly route = computed(() => {
    const slices = this.offer().slices;
    return {
      origin: slices[0]?.origin ?? '',
      destination: slices[slices.length - 1]?.destination ?? '',
    };
  });
  protected readonly price = computed(() => formatMoney(this.offer().price));
}
