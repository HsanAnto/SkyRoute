import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  inject,
  input,
  signal,
} from '@angular/core';

/**
 * The one place of a page or a field that announces politely. It stays in the page all the time, because screen
 * readers read only a change of a region they already know. For the same reason a text it starts with is written just
 * after the region itself. Each new text is read once.
 */
@Component({
  selector: 'sr-live-region',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<span class="sr-only" role="status" data-testid="live-region">{{
    known() ? text() : ''
  }}</span>`,
})
export class LiveRegion {
  readonly text = input('');
  protected readonly known = signal(false);

  constructor() {
    const destroyRef = inject(DestroyRef);
    afterNextRender(() => {
      const timer = setTimeout(() => this.known.set(true));
      destroyRef.onDestroy(() => clearTimeout(timer));
    });
  }
}
