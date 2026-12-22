import {
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  input,
  output,
  viewChild,
} from '@angular/core';
import { Offer } from '../../shared/search/search.model';
import { BookingAction } from './booking-action';
import { offerTitle } from './offer-title';
import { PriceBlock } from './price-block';
import { SliceRow } from './slice-row';

/** One offer. Its h3 says it all in one line for screen readers; the rest of the card shows the same. */
@Component({
  selector: 'sr-offer-card',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [BookingAction, PriceBlock, SliceRow],
  template: `
    <article #card tabindex="-1" data-testid="offer-card" [attr.aria-labelledby]="titleId">
      <h3 class="sr-only" [id]="titleId">{{ title() }}</h3>
      <div class="slices">
        @if (offer().sandbox) {
          <span class="sandbox" data-testid="sandbox">Sandbox</span>
        }
        @for (slice of offer().slices; track $index) {
          <sr-slice-row data-testid="slice" [slice]="slice" />
        }
      </div>
      <div class="price">
        <sr-price-block
          [price]="offer().price"
          [approximate]="offer().approximatePrice"
          [travelers]="travelers()"
        />
        <sr-booking-action [offer]="offer()" (searchAgain)="searchAgain.emit()" />
      </div>
    </article>
  `,
  styles: `
    article {
      display: grid;
      grid-template-columns: minmax(0, 1fr);
      gap: 1rem;
      padding: 1rem;
      border-radius: var(--sr-card-radius);
      background: var(--mat-sys-surface-variant);
    }
    .slices,
    .price {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
    }
    .sandbox {
      align-self: flex-start;
      padding: 0.125rem 0.5rem;
      border-radius: 8px;
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
      font: var(--mat-sys-label-large);
    }
    @media (min-width: 600px) {
      article {
        grid-template-columns: minmax(0, 1fr) minmax(12rem, 16rem);
      }
      .price {
        align-items: flex-end;
        text-align: end;
      }
    }
  `,
})
export class OfferCard {
  private static count = 0;

  readonly offer = input.required<Offer>();
  readonly travelers = input.required<number>();
  readonly searchAgain = output();

  protected readonly titleId = `offer-title-${OfferCard.count++}`;
  protected readonly title = computed(() => offerTitle(this.offer()));
  private readonly card = viewChild.required<ElementRef<HTMLElement>>('card');

  focus(): void {
    this.card().nativeElement.focus();
  }
}
