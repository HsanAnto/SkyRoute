import { ChangeDetectionStrategy, Component } from '@angular/core';

/** Fixed demo notice on every page (BR3.6). */
@Component({
  selector: 'app-footer',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <footer>
      <p data-testid="demo-notice">Demo project. Test data only. No real tickets or payments.</p>
    </footer>
  `,
  styles: `
    footer {
      padding: 1rem;
      border-top: 1px solid var(--mat-sys-outline-variant);
      font: var(--mat-sys-body-small);
    }
    p {
      margin: 0;
    }
  `,
})
export class AppFooter {}
