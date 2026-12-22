import { inject, Injectable } from '@angular/core';
import { catchError, map, Observable, of } from 'rxjs';
import { ApiClient } from '../core/api-client';
import { Airport } from '../shared/search/search.model';

export type AirportsOutcome =
  | { readonly kind: 'options'; readonly airports: readonly Airport[] }
  | { readonly kind: 'none' }
  | { readonly kind: 'unavailable' };

const MAX_OPTIONS = 10;

/** `GET /airports`: every answer becomes one of a fixed set of outcomes, and nothing is asked twice by itself. */
@Injectable({ providedIn: 'root' })
export class AirportsService {
  private readonly api = inject(ApiClient);

  suggest(text: string): Observable<AirportsOutcome> {
    return this.api.get<unknown>('/api/v1/airports', { query: text }).pipe(
      map(({ body }) => toOutcome(body)),
      catchError(() => of<AirportsOutcome>({ kind: 'unavailable' })),
    );
  }
}

/** The airport with exactly this code: one typed by the traveler, or one from the page address (WF3 step 4). */
export function airportWithCode(outcome: AirportsOutcome, code: string): Airport | null {
  return outcome.kind === 'options'
    ? (outcome.airports.find((airport) => airport.iataCode === code) ?? null)
    : null;
}

function toOutcome(body: unknown): AirportsOutcome {
  if (!Array.isArray(body)) {
    return { kind: 'unavailable' };
  }
  if (body.length === 0) {
    return { kind: 'none' };
  }
  const airports = body.filter(isAirport).slice(0, MAX_OPTIONS);
  return airports.length > 0 ? { kind: 'options', airports } : { kind: 'unavailable' };
}

function isAirport(value: unknown): value is Airport {
  const airport = value as Partial<Record<keyof Airport, unknown>> | null;
  return (
    typeof airport?.iataCode === 'string' &&
    /^[A-Z]{3}$/.test(airport.iataCode) &&
    typeof airport.name === 'string' &&
    typeof airport.city === 'string' &&
    typeof airport.country === 'string'
  );
}
