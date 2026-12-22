import { Injectable } from '@angular/core';
import { PreloadingStrategy, Route } from '@angular/router';
import { catchError, EMPTY, Observable, switchMap } from 'rxjs';

const LATEST_START_MS = 2000;

/**
 * Loads the parts of the other pages once the page shown has nothing left to do, so a press does not wait for them.
 * A part that fails here shows nothing: the router asks for it again when the page is opened.
 */
@Injectable({ providedIn: 'root' })
export class IdlePreloading implements PreloadingStrategy {
  preload(_route: Route, load: () => Observable<unknown>): Observable<unknown> {
    return whenIdle().pipe(
      switchMap(load),
      catchError(() => EMPTY),
    );
  }
}

function whenIdle(): Observable<void> {
  return new Observable((subscriber) => {
    const start = () => {
      subscriber.next();
      subscriber.complete();
    };
    // Safari has no idle callback.
    if (typeof requestIdleCallback === 'undefined') {
      const timer = setTimeout(start, LATEST_START_MS);
      return () => clearTimeout(timer);
    }
    const handle = requestIdleCallback(start, { timeout: LATEST_START_MS });
    return () => cancelIdleCallback(handle);
  });
}
