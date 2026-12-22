import { Component } from '@angular/core';
import { render } from '@testing-library/angular';
import { Icon, IconName } from './icon';

const NAMES: readonly IconName[] = ['swap', 'error', 'info', 'plus', 'minus', 'open-in-new'];

@Component({
  selector: 'sr-icon-host',
  imports: [Icon],
  template: `<button type="button"><sr-icon name="swap" />Swap</button>`,
})
class IconHost {}

describe('Icon', () => {
  it.each(NAMES)('draws "%s" and hides it from screen readers', async (name) => {
    const { container } = await render(Icon, { inputs: { name } });

    const svg = container.querySelector('svg');
    expect(svg).toHaveAttribute('aria-hidden', 'true');
    expect(svg?.querySelectorAll('path')).toHaveLength(1);
  });

  it('has a different drawing for each name', async () => {
    const drawings = new Set<string | null | undefined>();
    const { container, rerender } = await render(Icon, { inputs: { name: NAMES[0] } });
    for (const name of NAMES) {
      await rerender({ inputs: { name } });
      drawings.add(container.querySelector('path')?.getAttribute('d'));
    }
    expect(drawings.size).toBe(NAMES.length);
  });

  it('adds nothing to the name of the button that holds it', async () => {
    const { getByRole } = await render(IconHost);

    expect(getByRole('button')).toHaveAccessibleName('Swap');
  });

  it('accepts only the names it can draw', () => {
    // @ts-expect-error an unknown name does not compile, so an empty icon cannot be shipped
    const unknown: IconName = 'rocket';
    expect(NAMES).not.toContain(unknown);
  });
});
