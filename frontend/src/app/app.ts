import { DOCUMENT } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { AppFooter } from './shell/app-footer';
import { AppHeader } from './shell/app-header';
import { SkipLink } from './shell/skip-link';

export type Theme = 'light' | 'dark';

const DARK_QUERY = '(prefers-color-scheme: dark)';

/**
 * Page frame: skip link, header, main content and footer. The theme follows the system setting and changes with it.
 */
@Component({
  selector: 'app-root',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterOutlet, SkipLink, AppHeader, AppFooter],
  templateUrl: './app.html',
  styleUrl: './app.scss',
  host: {
    '[attr.data-theme]': 'theme()',
    '[style.color-scheme]': 'theme()',
  },
})
export class AppShell {
  protected readonly theme = signal<Theme>('light');

  constructor() {
    const query = inject(DOCUMENT).defaultView?.matchMedia?.(DARK_QUERY);
    if (!query) {
      return;
    }
    this.theme.set(query.matches ? 'dark' : 'light');
    const onChange = (event: MediaQueryListEvent) =>
      this.theme.set(event.matches ? 'dark' : 'light');
    query.addEventListener('change', onChange);
    inject(DestroyRef).onDestroy(() => query.removeEventListener('change', onChange));
  }
}
