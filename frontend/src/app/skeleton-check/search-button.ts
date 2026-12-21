import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';

/** "Search flights"; disabled while a search runs (BR3.1). */
@Component({
  selector: 'app-search-button',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule],
  template: `
    <button
      mat-flat-button
      type="button"
      data-testid="search-button"
      [disabled]="disabled()"
      (click)="pressed.emit()"
    >
      Search flights
    </button>
  `,
})
export class SearchButton {
  readonly disabled = input(false);
  readonly pressed = output<void>();
}
