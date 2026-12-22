/** A tab in place of the one of `window.open`; the real one is tested in both browsers (Playwright). */
export interface FakeTab {
  opener: unknown;
  closed: boolean;
  readonly document: Document;
  readonly location: { replace: (link: string) => void };
  readonly close: () => void;
}

export function fakeTab(): FakeTab {
  const tab: FakeTab = {
    opener: window,
    closed: false,
    document: document.implementation.createHTMLDocument(''),
    location: { replace: vi.fn() },
    close: vi.fn(() => {
      tab.closed = true;
    }),
  };
  return tab;
}

/** Makes `window.open` give these tabs in order; `null` is a tab the browser blocked. */
export function stubWindowOpen(...tabs: (FakeTab | null)[]) {
  const open = vi.spyOn(window, 'open');
  tabs.forEach((tab) => open.mockReturnValueOnce(tab as unknown as Window));
  return open;
}
