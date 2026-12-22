import { inject } from '@angular/core';
import { Router } from '@angular/router';

/**
 * `true` in the page the traveler opened SkyRoute with. There the browser decides where the focus is; every later
 * page puts it on its h1 (WF3 step 6). To be asked while the page is being created.
 */
export function openedFirst(): boolean {
  return inject(Router).lastSuccessfulNavigation() === null;
}
