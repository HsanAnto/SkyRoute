import { DOCUMENT } from '@angular/common';
import { inject, Injectable } from '@angular/core';

/**
 * Opens the tab that waits for a booking link (WF6). It must be called inside the press, because browsers block a
 * tab opened later. The way back from the tab to SkyRoute is cut at once, before anything else (NFR9.10).
 */
@Injectable({ providedIn: 'root' })
export class WaitingTabs {
  private readonly window = inject(DOCUMENT).defaultView;

  open(provider: string): WaitingTab {
    const tab = this.window?.open('', '_blank') ?? null;
    if (!tab) {
      return new WaitingTab(null);
    }
    tab.opener = null;
    try {
      const page = tab.document;
      page.documentElement.lang = 'en';
      page.documentElement.style.colorScheme = 'light dark';
      page.title = 'SkyRoute';
      page.body.style.fontFamily = 'sans-serif';
      page.body.textContent =
        `Getting your link from ${provider}... ` +
        'If nothing happens, close this tab and press the button again.';
    } catch (error) {
      // The tab works without its text; it still goes to the link or closes.
      console.debug('The waiting tab has no text', error);
    }
    return new WaitingTab(tab);
  }
}

/** One opened tab; it is used once and then forgotten. */
export class WaitingTab {
  constructor(private tab: Window | null) {}

  /** Sends the tab to a checked link. `false` when the browser blocked the tab or the traveler closed it. */
  goTo(link: string): boolean {
    const tab = this.take();
    if (!tab) {
      return false;
    }
    tab.location.replace(link);
    return true;
  }

  close(): void {
    this.take()?.close();
  }

  private take(): Window | null {
    const tab = this.tab;
    this.tab = null;
    return tab && !tab.closed ? tab : null;
  }
}
