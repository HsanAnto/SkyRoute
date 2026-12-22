import { ChangeDetectionStrategy, Component } from '@angular/core';

/** Three empty cards while a search runs. Screen readers get "Searching flights" instead. */
@Component({
  selector: 'sr-loading-cards',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @for (card of [1, 2, 3]; track card) {
      <div class="card" data-testid="loading-card">
        <div class="line"></div>
        <div class="line short"></div>
      </div>
    }
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: 1rem;
    }
    .card {
      padding: 1.5rem 1rem;
      border-radius: var(--sr-card-radius);
      background: var(--mat-sys-surface-variant);
    }
    .line {
      width: 60%;
      height: 1rem;
      border-radius: 4px;
      background: var(--mat-sys-outline-variant);
    }
    .short {
      width: 30%;
      margin-top: 1rem;
    }
    @media (prefers-reduced-motion: no-preference) {
      .line {
        animation: waiting 1.5s ease-in-out infinite alternate;
      }
    }
    @keyframes waiting {
      to {
        opacity: 0.4;
      }
    }
  `,
  host: { 'aria-hidden': 'true' },
})
export class LoadingCards {}
