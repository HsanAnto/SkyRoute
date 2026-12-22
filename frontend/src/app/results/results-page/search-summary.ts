import {
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  input,
  output,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { passengersText } from '../../shared/format/formats';
import { SrDatePipe } from '../../shared/format/pipes';
import { CHANGE_SEARCH } from '../../shared/page-messages';
import { CABINS, Search } from '../../shared/search/search.model';

/** The search as the h1 of the page, for example "BOG -> MAD 10 Mar - 24 Mar 1 adult Economy USD". */
@Component({
  selector: 'sr-search-summary',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule, SrDatePipe],
  template: `
    <h1 #heading tabindex="-1" data-testid="search-summary">
      <span>
        {{ search().from }}
        <span aria-hidden="true">-></span>
        <span class="sr-only">to</span>
        {{ search().to }}
      </span>
      <span>
        {{ search().depart | srDate: 'short' }}
        @if (search().return; as back) {
          - {{ back | srDate: 'short' }}
        }
      </span>
      <span>{{ passengers() }}</span>
      <span>{{ cabin() }}</span>
      <span>{{ search().currency }}</span>
    </h1>
    <button
      matButton="outlined"
      type="button"
      data-testid="change-search"
      (click)="changePressed.emit()"
    >
      {{ change }}
    </button>
  `,
  styles: `
    :host {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 0.75rem;
    }
    h1 {
      display: flex;
      flex-wrap: wrap;
      gap: 0.25rem 1rem;
      margin: 0;
      font: var(--mat-sys-title-large);
    }
    button {
      min-height: 2.75rem;
    }
  `,
})
export class SearchSummary {
  readonly search = input.required<Search>();
  readonly changePressed = output();

  protected readonly change = CHANGE_SEARCH;
  protected readonly passengers = computed(() => passengersText(this.search().passengers));
  protected readonly cabin = computed(
    () => CABINS.find(({ value }) => value === this.search().cabin)?.label,
  );
  private readonly heading = viewChild.required<ElementRef<HTMLElement>>('heading');

  focus(): void {
    this.heading().nativeElement.focus();
  }
}
