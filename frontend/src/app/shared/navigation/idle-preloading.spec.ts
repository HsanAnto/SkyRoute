import { of, throwError } from 'rxjs';
import { IdlePreloading } from './idle-preloading';

describe('IdlePreloading', () => {
  const strategy = new IdlePreloading();

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.useRealTimers();
  });

  it('loads a page only when the browser is idle', () => {
    const idle: (() => void)[] = [];
    vi.stubGlobal('requestIdleCallback', (callback: () => void) => idle.push(callback));
    vi.stubGlobal('cancelIdleCallback', vi.fn());
    const load = vi.fn(() => of('page'));

    strategy.preload({}, load).subscribe();
    expect(load).not.toHaveBeenCalled();
    idle.forEach((callback) => callback());

    expect(load).toHaveBeenCalledOnce();
  });

  it('waits 2 seconds in a browser that cannot say when it is idle', () => {
    vi.useFakeTimers();
    vi.stubGlobal('requestIdleCallback', undefined);
    const load = vi.fn(() => of('page'));

    strategy.preload({}, load).subscribe();
    vi.advanceTimersByTime(1999);
    expect(load).not.toHaveBeenCalled();
    vi.advanceTimersByTime(1);

    expect(load).toHaveBeenCalledOnce();
  });

  it('says nothing when a page does not load', () => {
    vi.stubGlobal('requestIdleCallback', (callback: () => void) => {
      callback();
      return 1;
    });
    vi.stubGlobal('cancelIdleCallback', vi.fn());
    const failed = vi.fn();

    strategy.preload({}, () => throwError(() => new Error('down'))).subscribe({ error: failed });

    expect(failed).not.toHaveBeenCalled();
  });
});
