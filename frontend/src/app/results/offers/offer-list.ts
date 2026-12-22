import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  Injector,
  input,
  output,
  viewChildren,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Offer } from '../../shared/search/search.model';
import { OfferCard } from './offer-card';

/**
 * The cards in the order of the answer. Only the first `shown` are in the page (NFR1.2); "Show more" asks for more and
 * then moves the focus to the first new card.
 */
@Component({
  selector: 'sr-offer-list',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule, OfferCard],
  template: `
    @for (offer of visible(); track offer.offerId) {
      <sr-offer-card [offer]="offer" [travelers]="travelers()" (searchAgain)="searchAgain.emit()" />
    }
    @if (visible().length < offers().length) {
      <button matButton="outlined" type="button" data-testid="show-more" (click)="showMore()">
        Show more ({{ visible().length }} of {{ offers().length }} shown)
      </button>
    }
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: 1rem;
    }
    button {
      align-self: center;
      min-height: 2.75rem;
    }
  `,
})
export class OfferList {
  readonly offers = input.required<readonly Offer[]>();
  readonly shown = input.required<number>();
  readonly travelers = input.required<number>();
  readonly morePressed = output();
  readonly searchAgain = output();

  protected readonly visible = computed(() => this.offers().slice(0, this.shown()));
  private readonly cards = viewChildren(OfferCard);
  private readonly injector = inject(Injector);

  protected showMore(): void {
    const firstNew = this.visible().length;
    this.morePressed.emit();
    afterNextRender(() => this.cards()[firstNew]?.focus(), { injector: this.injector });
  }
}
