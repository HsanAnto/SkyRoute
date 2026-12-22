import { ChangeDetectionStrategy, Component, output } from '@angular/core';
import { MatIconButton } from '@angular/material/button';
import { Icon } from '../../shared/icon/icon';

/** Exchanges From and To; the focus stays on it. */
@Component({
  selector: 'sr-swap-button',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon, MatIconButton],
  template: `
    <button
      matIconButton
      type="button"
      aria-label="Swap From and To"
      data-testid="swap"
      (click)="swapped.emit()"
    >
      <sr-icon name="swap" />
    </button>
  `,
  styles: `
    :host {
      display: block;
    }
  `,
})
export class SwapButton {
  readonly swapped = output();
}
