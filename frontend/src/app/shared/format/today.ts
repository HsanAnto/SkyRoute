import { InjectionToken } from '@angular/core';

/** The current date and time, asked each time it is needed; replaceable in tests. */
export const TODAY = new InjectionToken<() => Date>('TODAY', {
  providedIn: 'root',
  factory: () => () => new Date(),
});
