import { render, screen, waitFor } from '@testing-library/angular';
import { LiveRegion } from './live-region';

describe('LiveRegion', () => {
  it('is in the page before it has a text, and changes in place', async () => {
    const { rerender } = await render(LiveRegion);
    const region = screen.getByRole('status');
    expect(region.textContent).toBe('');

    await rerender({ inputs: { text: 'Searching flights' } });

    await waitFor(() => expect(region).toHaveTextContent(/^Searching flights$/));
    expect(screen.getByRole('status')).toBe(region);
  });

  it('writes a text it starts with only after the region is in the page', async () => {
    const seen: string[] = [];
    const observer = new MutationObserver(() => seen.push(document.body.textContent ?? ''));
    observer.observe(document.body, { childList: true, subtree: true, characterData: true });

    await render(LiveRegion, { inputs: { text: 'Searching flights' } });
    await screen.findByText('Searching flights');
    observer.disconnect();

    expect(seen[0]).toBe('');
    expect(seen.at(-1)).toBe('Searching flights');
  });
});
