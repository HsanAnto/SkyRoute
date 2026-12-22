import { render, screen } from '@testing-library/angular';
import userEvent from '@testing-library/user-event';
import { CORRELATION_ID } from '../../../testing/answers';
import { Notice } from './notice';

describe('Notice', () => {
  it.each(['error', 'info'] as const)('shows words beside the %s icon', async (kind) => {
    const { container } = await render(Notice, { inputs: { kind, text: 'No flights found.' } });

    expect(screen.getByText('No flights found.')).toBeVisible();
    expect(container.querySelector('svg')).toHaveAttribute('aria-hidden', 'true');
    expect(screen.queryByRole('button')).toBeNull();
  });

  it('shows the reference only when it is given', async () => {
    const { rerender } = await render(Notice, {
      inputs: { kind: 'error', text: 'Failed.', reference: CORRELATION_ID },
    });
    expect(screen.getByText(`Reference: ${CORRELATION_ID}`)).toBeVisible();

    await rerender({ inputs: { kind: 'error', text: 'Failed.', reference: null } });
    expect(screen.queryByText(/Reference/)).toBeNull();
  });

  it('has one button that tells the page it was pressed', async () => {
    const acted = vi.fn();
    await render(Notice, {
      inputs: { kind: 'error', text: 'Failed.', action: 'Try again' },
      on: { acted },
    });

    await userEvent.click(screen.getByRole('button', { name: 'Try again' }));

    expect(acted).toHaveBeenCalledOnce();
  });

  it('is an alert only when asked, so a text the page announces is not read twice', async () => {
    await render(
      `<sr-notice kind="error" text="Read at once." alert /><sr-notice kind="error" text="Quiet." />`,
      { imports: [Notice] },
    );

    expect(screen.getAllByRole('alert')).toHaveLength(1);
    expect(screen.getByRole('alert')).toHaveTextContent('Read at once.');
  });

  it('can take the focus, so it is read first', async () => {
    const { fixture, container } = await render(Notice, {
      inputs: { kind: 'error', text: 'Check the marked fields.' },
    });

    fixture.componentInstance.focus();

    expect(container).toHaveFocus();
  });
});
