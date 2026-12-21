import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { Offer } from './search.model';
import { StubOfferItem } from './stub-offer-item';

/** The stub offers of the last search, one item each. */
@Component({
  selector: 'app-stub-offer-list',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [StubOfferItem],
  template: `
    @if (offers().length > 0) {
      <ul data-testid="offer-list" aria-label="Stub offers">
        @for (offer of offers(); track offer.offerId) {
          <li data-testid="offer-item"><app-stub-offer-item [offer]="offer" /></li>
        }
      </ul>
    }
  `,
  styles: `
    ul {
      list-style: none;
      padding: 0;
      display: grid;
      gap: 0.5rem;
    }
  `,
})
export class StubOfferList {
  readonly offers = input.required<readonly Offer[]>();
}
