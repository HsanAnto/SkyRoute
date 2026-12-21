import { DOCUMENT } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject } from '@angular/core';

/** First focusable element of every page; moves keyboard focus to the main content. */
@Component({
  selector: 'app-skip-link',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<a
    class="skip-link"
    href="#main-content"
    data-testid="skip-link"
    (click)="skip($event)"
    >Skip to main content</a
  >`,
  styles: `
    .skip-link {
      position: absolute;
      left: 0.5rem;
      top: -3rem;
      z-index: 10;
      padding: 0.5rem 1rem;
      background: var(--mat-sys-primary);
      color: var(--mat-sys-on-primary);
      border-radius: 0.25rem;
    }
    .skip-link:focus {
      top: 0.5rem;
    }
  `,
})
export class SkipLink {
  private readonly document = inject(DOCUMENT);

  protected skip(event: Event): void {
    const main = this.document.getElementById('main-content');
    if (main) {
      event.preventDefault();
      main.focus();
    }
  }
}
