import { SearchOutcome } from '../search.service';

/** What the results page shows (functional-spec.md, Results page). After a `400` the search page opens instead. */
export type ResultsState =
  | { readonly kind: 'searching'; readonly slow: boolean }
  | Exclude<SearchOutcome, { kind: 'refused' }>;

export const NO_FLIGHTS =
  'No flights found for these dates. Try nearby dates or a different airport.'; // M8
export const PAUSED = 'Flight sites are paused to protect free usage limits. Try again tomorrow.'; // M12
