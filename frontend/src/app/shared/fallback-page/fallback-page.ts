import { DOCUMENT } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { NavigationError, RedirectCommand, Route, Router } from '@angular/router';
import { Notice } from '../notice/notice';
import { NOT_REACHED, TRY_AGAIN } from '../page-messages';

/**
 * Shown in place of a page whose part does not load, for example while the web server restarts. It is in the start
 * files, so it needs nothing that is loaded later. The address stays the one the traveler was going to, and "Try
 * again" opens it anew from the server, so the search in it is not lost.
 */
@Component({
  selector: 'sr-fallback-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Notice],
  template: `
    <h1 class="sr-only">This page did not load</h1>
    <sr-notice kind="error" alert [text]="text" [action]="action" (acted)="tryAgain()" />
  `,
})
export class FallbackPage {
  private readonly location = inject(DOCUMENT).location;
  protected readonly text = NOT_REACHED;
  protected readonly action = TRY_AGAIN;

  protected tryAgain(): void {
    this.location.reload();
  }
}

const PATH = 'page-not-loaded';

/** Only the error handling below leads here: opened by hand, this address shows the search page. */
export const fallbackRoute: Route = {
  path: PATH,
  title: 'SkyRoute',
  component: FallbackPage,
  canMatch: [() => inject(Router).currentNavigation()?.extras.info === PATH],
};

/** For `withNavigationErrorHandler`: a failed page is replaced by the fallback page under the same address. */
export function showFallbackPage(error: NavigationError): RedirectCommand {
  const router = inject(Router);
  return new RedirectCommand(router.parseUrl(`/${PATH}`), { browserUrl: error.url, info: PATH });
}
