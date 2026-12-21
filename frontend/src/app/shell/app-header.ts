import { ChangeDetectionStrategy, Component } from '@angular/core';
import { MatToolbarModule } from '@angular/material/toolbar';

/**
 * Brand only. "My bookings" and "Sign in" stay hidden until booking arrives in phase 3 (BR3.7).
 */
@Component({
  selector: 'app-header',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatToolbarModule],
  template: `
    <header>
      <mat-toolbar>
        <span class="brand" data-testid="brand">SkyRoute</span>
      </mat-toolbar>
    </header>
  `,
  styles: `
    .brand {
      font: var(--mat-sys-title-large);
    }
  `,
})
export class AppHeader {}
