import { CalendarDate, fromIso, localDay, toIso } from './calendar-date';
import {
  departureProblem,
  FieldProblem,
  passengerProblem,
  readAirportCode,
  returnProblem,
} from './search-rules';
import {
  Cabin,
  CABINS,
  CURRENCIES,
  Currency,
  Passengers,
  Search,
  STARTING_CABIN,
  STARTING_CURRENCY,
  STARTING_PASSENGERS,
} from './search.model';

// The search in the address of both pages (R4). This is the only place that reads it: a wrong value is dropped here,
// so no other code sees it.

export type SearchField = 'from' | 'to' | 'depart' | 'return' | 'passengers' | 'cabin' | 'currency';

/** The parameters of a page address; Angular's `ParamMap` fits. */
export interface AddressParams {
  has(name: string): boolean;
  getAll(name: string): string[];
}

/** What the form starts with: valid values are filled in, and a missing or wrong airport or date is `null`. */
export interface SearchDraft {
  readonly roundTrip: boolean;
  readonly from: string | null;
  readonly to: string | null;
  readonly depart: CalendarDate | null;
  readonly return: CalendarDate | null;
  readonly passengers: Passengers;
  readonly cabin: Cabin;
  readonly currency: Currency;
}

export type FieldProblems = Readonly<Partial<Record<SearchField, FieldProblem>>>;

export interface AddressReading {
  /** `true` when the address has none of the search parameters. */
  readonly empty: boolean;
  /** The checked search, or `null` when a field is missing or wrong. */
  readonly search: Search | null;
  readonly draft: SearchDraft;
  readonly problems: FieldProblems;
}

const NAMES = [
  'from',
  'to',
  'depart',
  'return',
  'adults',
  'children',
  'infants',
  'cabin',
  'currency',
] as const;
type Name = (typeof NAMES)[number];

/** Longer than any valid value; a longer text is wrong without looking at it. */
const MAX_LENGTH = 20;

export function toAddress(search: Search): Record<string, string> {
  return {
    from: search.from,
    to: search.to,
    depart: toIso(search.depart),
    ...(search.return ? { return: toIso(search.return) } : {}),
    adults: String(search.passengers.adults),
    children: String(search.passengers.children),
    infants: String(search.passengers.infants),
    cabin: search.cabin,
    currency: search.currency,
  };
}

export function readAddress(params: AddressParams, now: Date): AddressReading {
  const empty = !NAMES.some((name) => params.has(name));
  const problems: Partial<Record<SearchField, FieldProblem>> = {};

  const roundTrip = empty || params.has('return');
  const from = readAirportCode(single(params, 'from') ?? '');
  const destination = readAirportCode(single(params, 'to') ?? '');
  const to = destination === from ? null : destination;
  if (!from) {
    problems.from = 'airport';
  }
  if (!to) {
    problems.to = destination ? 'same-airport' : 'airport';
  }

  const depart = readDate(params, 'depart', (date) => departureProblem(date, now));
  if (depart.problem) {
    problems.depart = depart.problem;
  }
  const back = readDate(params, 'return', (date) => returnProblem(date, depart.date));
  if (roundTrip && back.problem) {
    problems.return = back.problem;
  }

  const passengers = readPassengers(params);
  const cabin = CABINS.find((option) => option.value === single(params, 'cabin'))?.value;
  const currency = CURRENCIES.find((value) => value === single(params, 'currency'));
  if (!passengers) {
    problems.passengers = 'usual-value';
  }
  if (!cabin) {
    problems.cabin = 'usual-value';
  }
  if (!currency) {
    problems.currency = 'usual-value';
  }

  const draft: SearchDraft = {
    roundTrip,
    from,
    to,
    depart: depart.date,
    return: back.date,
    passengers: passengers ?? STARTING_PASSENGERS,
    cabin: cabin ?? STARTING_CABIN,
    currency: currency ?? STARTING_CURRENCY,
  };
  if (empty) {
    return { empty, search: null, draft: { ...draft, depart: localDay(now) }, problems: {} };
  }
  const complete =
    Object.keys(problems).length === 0 && from !== null && to !== null && depart.date !== null;
  return {
    empty,
    search: complete
      ? {
          from,
          to,
          depart: depart.date,
          return: draft.return,
          passengers: draft.passengers,
          cabin: draft.cabin,
          currency: draft.currency,
        }
      : null,
    draft,
    problems,
  };
}

/** The value of a parameter given exactly once and not too long; `null` in every other case. */
function single(params: AddressParams, name: Name): string | null {
  const values = params.getAll(name);
  return values.length === 1 && values[0].length <= MAX_LENGTH ? values[0] : null;
}

interface DateReading {
  /** `null` when the date is missing or wrong. */
  readonly date: CalendarDate | null;
  readonly problem: FieldProblem | null;
}

function readDate(
  params: AddressParams,
  name: 'depart' | 'return',
  check: (date: CalendarDate | null) => FieldProblem | null,
): DateReading {
  const given = params.getAll(name).some((value) => value !== '');
  const date = fromIso(single(params, name) ?? '');
  if (given && !date) {
    return { date: null, problem: 'unreadable-date' };
  }
  const problem = check(date);
  return { date: problem ? null : date, problem };
}

function readPassengers(params: AddressParams): Passengers | null {
  const adults = readCount(params, 'adults', null);
  const children = readCount(params, 'children', 0);
  const infants = readCount(params, 'infants', 0);
  if (adults === null || children === null || infants === null) {
    return null;
  }
  const passengers = { adults, children, infants };
  return passengerProblem(passengers) ? null : passengers;
}

function readCount(params: AddressParams, name: Name, missing: number | null): number | null {
  if (!params.has(name)) {
    return missing;
  }
  const value = single(params, name);
  return value !== null && /^\d$/.test(value) ? Number(value) : null;
}
