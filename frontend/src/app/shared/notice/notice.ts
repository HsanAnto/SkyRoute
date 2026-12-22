import {
  booleanAttribute,
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  inject,
  input,
  output,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Icon } from '../icon/icon';

/**
 * A message of a page or a card: an icon beside words, at most one button, and the reference of the failed call when
 * there is one (R6). With `alert`, screen readers read it as soon as it appears; without it, the page announces the
 * text or moves the focus to it, so nothing is read twice.
 */
@Component({
  selector: 'sr-notice',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon, MatButtonModule],
  template: `
    <sr-icon [name]="kind()" />
    <div class="content">
      <p data-testid="notice-text">{{ text() }}</p>
      @if (reference(); as id) {
        <p class="reference" data-testid="notice-reference">Reference: {{ id }}</p>
      }
      <ng-content />
      @if (action(); as label) {
        <button
          matButton="outlined"
          type="button"
          data-testid="notice-action"
          (click)="acted.emit()"
        >
          {{ label }}
        </button>
      }
    </div>
  `,
  styles: `
    :host {
      display: flex;
      gap: 0.75rem;
      padding: 1rem;
      border: 1px solid var(--mat-sys-outline);
      border-radius: var(--sr-card-radius);
      background: var(--mat-sys-surface-variant);
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-body-large);
    }
    :host([data-kind='error']) sr-icon {
      color: var(--mat-sys-error);
    }
    .content {
      display: flex;
      flex-direction: column;
      align-items: flex-start;
      gap: 0.5rem;
      min-width: 0;
    }
    p {
      margin: 0;
      overflow-wrap: anywhere;
    }
    .reference {
      font: var(--mat-sys-body-small);
    }
    button {
      min-height: 2.75rem;
    }
  `,
  host: {
    tabindex: '-1',
    '[attr.data-kind]': 'kind()',
    '[attr.role]': "alert() ? 'alert' : null",
  },
})
export class Notice {
  readonly kind = input.required<'error' | 'info'>();
  readonly text = input.required<string>();
  readonly action = input<string>();
  /** The correlation ID of the call that failed. */
  readonly reference = input<string | null>();
  readonly alert = input(false, { transform: booleanAttribute });
  readonly acted = output();

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  focus(): void {
    this.host.nativeElement.focus();
  }
}
