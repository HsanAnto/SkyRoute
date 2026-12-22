import { inject, Injectable } from '@angular/core';
import { catchError, map, Observable, of } from 'rxjs';
import { ApiClient, ApiError, ApiResponse } from '../core/api-client';
import { SearchField } from '../shared/search/search-address';
import { Offer, ProviderStatus, Search, toRequest } from '../shared/search/search.model';
import { isOffer } from './offer-check';

export type SearchOutcome =
  | { readonly kind: 'offers'; readonly offers: readonly Offer[] }
  | { readonly kind: 'no-flights' }
  | { readonly kind: 'paused' }
  /** A `400`; `fields` is empty when it names no field the page knows. */
  | {
      readonly kind: 'refused';
      readonly fields: readonly SearchField[];
      readonly correlationId: string;
    }
  | { readonly kind: 'not-reached'; readonly correlationId: string | null };

/** Fields of the API and the fields of the form that hold them (R5). */
const FIELDS: ReadonlyMap<string, SearchField> = new Map<string, SearchField>([
  ['origin', 'from'],
  ['destination', 'to'],
  ['departureDate', 'depart'],
  ['returnDate', 'return'],
  ['passengers', 'passengers'],
  ['cabin', 'cabin'],
  ['currency', 'currency'],
]);

/**
 * `POST /searches`: one request for each call, never repeated, and every answer becomes one of a fixed set of
 * outcomes (WF4). Leaving the subscription cancels the request.
 */
@Injectable({ providedIn: 'root' })
export class SearchService {
  private readonly api = inject(ApiClient);

  search(search: Search): Observable<SearchOutcome> {
    return this.api.post<unknown>('/api/v1/searches', toRequest(search)).pipe(
      map(toOutcome),
      catchError((error: unknown) => of(toFailure(error))),
    );
  }
}

function toOutcome({ body, correlationId }: ApiResponse<unknown>): SearchOutcome {
  const { offers, providers } = body as { offers?: unknown; providers?: unknown };
  if (!Array.isArray(offers) || !Array.isArray(providers)) {
    return { kind: 'not-reached', correlationId };
  }
  if (offers.length === 0) {
    return { kind: everyProviderIsPaused(providers) ? 'paused' : 'no-flights' };
  }
  const usable = offers.filter(isOffer);
  return usable.length > 0
    ? { kind: 'offers', offers: usable }
    : { kind: 'not-reached', correlationId };
}

function everyProviderIsPaused(providers: readonly (Partial<ProviderStatus> | null)[]): boolean {
  return (
    providers.length > 0 && providers.every((provider) => provider?.status === 'SKIPPED_QUOTA')
  );
}

function toFailure(error: unknown): SearchOutcome {
  if (!(error instanceof ApiError)) {
    return { kind: 'not-reached', correlationId: null };
  }
  const { correlationId } = error;
  if (error.status !== 400) {
    return { kind: 'not-reached', correlationId };
  }
  const fields = error.refusedFields
    .map((name) => FIELDS.get(name.split('.')[0]))
    .filter((field) => field !== undefined);
  return { kind: 'refused', fields: [...new Set(fields)], correlationId };
}
