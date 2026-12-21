import { provideRouter } from '@angular/router';
import { render, screen } from '@testing-library/angular';
import userEvent from '@testing-library/user-event';
import { AppShell } from './app';

interface FakeMediaQuery {
  matches: boolean;
  media: string;
  listeners: ((event: MediaQueryListEvent) => void)[];
  addEventListener: (type: string, listener: (event: MediaQueryListEvent) => void) => void;
  removeEventListener: (type: string, listener: (event: MediaQueryListEvent) => void) => void;
}

function fakeMatchMedia(matches: boolean): FakeMediaQuery {
  const query: FakeMediaQuery = {
    matches,
    media: '(prefers-color-scheme: dark)',
    listeners: [],
    addEventListener: (_type, listener) => query.listeners.push(listener),
    removeEventListener: (_type, listener) => {
      query.listeners = query.listeners.filter((l) => l !== listener);
    },
  };
  vi.stubGlobal(
    'matchMedia',
    vi.fn(() => query),
  );
  return query;
}

async function renderShell() {
  return render(AppShell, { providers: [provideRouter([])] });
}

describe('AppShell', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('shows the demo notice in the footer', async () => {
    await renderShell();

    expect(screen.getByRole('contentinfo')).toHaveTextContent(
      'Demo project. Test data only. No real tickets or payments.',
    );
  });

  it('shows only the brand in the header, with no booking or sign-in entries', async () => {
    await renderShell();

    const header = screen.getByRole('banner');
    expect(header).toHaveTextContent('SkyRoute');
    expect(screen.queryByText(/my bookings/i)).not.toBeInTheDocument();
    expect(screen.queryByText(/sign in/i)).not.toBeInTheDocument();
  });

  it('makes the skip link the first focusable element and moves focus to main', async () => {
    const user = userEvent.setup();
    await renderShell();

    await user.tab();
    const skipLink = screen.getByRole('link', { name: 'Skip to main content' });
    expect(skipLink).toHaveFocus();

    await user.keyboard('{Enter}');
    expect(screen.getByRole('main')).toHaveFocus();
  });

  it('follows the system theme and its changes', async () => {
    const query = fakeMatchMedia(true);
    const { container, fixture } = await renderShell();
    const host = container as HTMLElement;

    expect(host).toHaveAttribute('data-theme', 'dark');
    expect(host.style.colorScheme).toBe('dark');

    query.listeners.forEach((listener) => listener({ matches: false } as MediaQueryListEvent));
    fixture.detectChanges();

    expect(host).toHaveAttribute('data-theme', 'light');
  });

  it('uses the light theme when the system prefers light', async () => {
    fakeMatchMedia(false);
    const { container } = await renderShell();

    expect(container as HTMLElement).toHaveAttribute('data-theme', 'light');
  });
});
