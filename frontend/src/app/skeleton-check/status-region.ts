import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

export type CheckState = 'idle' | 'searching' | 'results' | 'failed';

/**
 * Announces the S0 state: a polite live region for progress and results, an assertive one for the error (BR3.2,
 * BR3.4). Both regions stay in the page so screen readers pick up every change. The error is shown with text and an
 * icon that has a text label, never by color alone.
 */
@Component({
  selector: 'app-status-region',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <p class="status" role="status" aria-live="polite" data-testid="status-polite">
      {{ politeText() }}
    </p>
    <div class="error" role="alert" aria-live="assertive" data-testid="status-error">
      @if (state() === 'failed') {
        <svg
          class="error-icon"
          role="img"
          aria-label="Error"
          viewBox="0 0 24 24"
          width="20"
          height="20"
        >
          <path
            fill="currentColor"
            d="M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20Zm1 15h-2v-2h2v2Zm0-4h-2V7h2v6Z"
          />
        </svg>
        <span>The search service did not answer. Correlation ID: {{ correlationId() }}.</span>
      }
    </div>
  `,
  styles: `
    .status {
      min-height: 1.5rem;
    }
    .error {
      display: flex;
      align-items: center;
      gap: 0.5rem;
      color: var(--mat-sys-error);
    }
    .error-icon {
      flex: none;
    }
  `,
})
export class StatusRegion {
  readonly state = input.required<CheckState>();
  readonly count = input(0);
  readonly correlationId = input<string | null>(null);

  protected readonly politeText = computed(() => {
    switch (this.state()) {
      case 'searching':
        return 'Searching';
      case 'results': {
        const count = this.count();
        return `${count} stub ${count === 1 ? 'offer' : 'offers'} received. Correlation ID: ${this.correlationId()}`;
      }
      default:
        return '';
    }
  });
}
