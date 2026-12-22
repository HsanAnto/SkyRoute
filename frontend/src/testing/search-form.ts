import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { fireEvent, screen } from '@testing-library/angular';
import { Observable, of, Subject } from 'rxjs';
import { AirportsOutcome, AirportsService } from '../app/search/airports.service';
import { FormStart } from '../app/search/search-form/search-form';
import { TODAY } from '../app/shared/format/today';
import { readAddress } from '../app/shared/search/search-address';
import { Airport } from '../app/shared/search/search.model';
import { BOGOTA, MADRID } from './answers';

/** 5 January 2027, noon, for every test of the pages. */
export const NOW = new Date(2027, 0, 5, 12);

export const GOOD_PARAMS: Record<string, string> = {
  from: 'BOG',
  to: 'MAD',
  depart: '2027-03-10',
  return: '2027-03-24',
  adults: '1',
  children: '0',
  infants: '0',
  cabin: 'ECONOMY',
  currency: 'USD',
};

/** The parameters of a page address, as Angular's `ParamMap`. */
export function params(values: Record<string, string>) {
  return {
    has: (name: string) => name in values,
    getAll: (name: string) => (name in values ? [values[name]] : []),
  };
}

export function startOf(values: Record<string, string> = {}): FormStart {
  return readAddress(params(values), NOW);
}

const AIRPORTS: readonly Airport[] = [BOGOTA, MADRID];

/** Answers at once from two airports, or when the test says so with `hold`. */
export class FakeAirports implements Pick<AirportsService, 'suggest'> {
  readonly asked: string[] = [];
  readonly held = new Map<string, Subject<AirportsOutcome>>();
  failing = false;

  suggest(text: string): Observable<AirportsOutcome> {
    this.asked.push(text);
    const held = this.held.get(text);
    return held ?? of(this.answerTo(text));
  }

  /** The answer for this text waits until `next` is called on what is returned. */
  hold(text: string): Subject<AirportsOutcome> {
    const held = new Subject<AirportsOutcome>();
    this.held.set(text, held);
    return held;
  }

  answerTo(text: string): AirportsOutcome {
    if (this.failing) {
      return { kind: 'unavailable' };
    }
    const airports = AIRPORTS.filter(({ iataCode, city }) =>
      `${iataCode} ${city}`.toLowerCase().includes(text.toLowerCase()),
    );
    return airports.length > 0 ? { kind: 'options', airports } : { kind: 'none' };
  }
}

export function provideFormFakes(airports: FakeAirports, today: () => Date = () => NOW) {
  return [
    { provide: AirportsService, useValue: airports },
    { provide: TODAY, useValue: today },
    // jsdom never ends an animation, so a closed sheet would stay in the page.
    { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
  ];
}

/** Material reads only `keyCode`, which user-event does not send; Playwright proves the real keyboard. */
export function pressKey(key: 'Escape' | 'Enter' | 'ArrowDown'): void {
  const keyCode = { Escape: 27, Enter: 13, ArrowDown: 40 }[key];
  fireEvent.keyDown(document.activeElement as Element, { key, keyCode });
}

export function fromInput(): HTMLInputElement {
  return screen.getByTestId('airport-from');
}

export function toInput(): HTMLInputElement {
  return screen.getByTestId('airport-to');
}
