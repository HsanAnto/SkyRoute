import { CalendarDate, toIso } from './calendar-date';

// Types of contracts/openapi/public-search.yaml (C1), only the parts the pages use.

export type Cabin = 'ECONOMY' | 'PREMIUM_ECONOMY' | 'BUSINESS' | 'FIRST';
export type Currency = 'USD' | 'EUR' | 'COP';

export interface Airport {
  readonly iataCode: string;
  readonly name: string;
  readonly city: string;
  readonly country: string;
}

export interface Passengers {
  readonly adults: number;
  readonly children: number;
  readonly infants: number;
}

export interface SearchRequest {
  readonly origin: string;
  readonly destination: string;
  readonly departureDate: string;
  readonly returnDate?: string;
  readonly passengers: Passengers;
  readonly cabin: Cabin;
  readonly currency: Currency;
}

/** The amount is a decimal text and is never turned into a floating-point number. */
export interface Money {
  readonly amount: string;
  readonly currency: string;
}

export interface Segment {
  readonly carrier: string;
  readonly carrierName?: string;
  readonly flightNumber: string;
  readonly origin: string;
  readonly destination: string;
  /** Local time of the airport, for example `2027-03-10T15:35`. */
  readonly departure: string;
  readonly arrival: string;
}

export interface Slice {
  readonly origin: string;
  readonly destination: string;
  readonly durationMinutes: number;
  readonly stops: number;
  readonly segments: readonly Segment[];
}

export interface Offer {
  /** Opaque: never read or shortened. */
  readonly offerId: string;
  readonly provider: string;
  readonly price: Money;
  readonly approximatePrice: boolean;
  readonly bookingLink?: string;
  readonly bookingLinkOnRequest?: boolean;
  readonly sandbox?: boolean;
  readonly slices: readonly Slice[];
}

export interface ProviderStatus {
  readonly provider: string;
  readonly status: string;
}

/** A search that passed every rule (R1 to R3). */
export interface Search {
  readonly from: string;
  readonly to: string;
  readonly depart: CalendarDate;
  /** `null` for one way. */
  readonly return: CalendarDate | null;
  readonly passengers: Passengers;
  readonly cabin: Cabin;
  readonly currency: Currency;
}

export const CABINS: readonly { readonly value: Cabin; readonly label: string }[] = [
  { value: 'ECONOMY', label: 'Economy' },
  { value: 'PREMIUM_ECONOMY', label: 'Premium economy' },
  { value: 'BUSINESS', label: 'Business' },
  { value: 'FIRST', label: 'First' },
];

export const CURRENCIES: readonly Currency[] = ['USD', 'EUR', 'COP'];

export const STARTING_PASSENGERS: Passengers = { adults: 1, children: 0, infants: 0 };
export const STARTING_CABIN: Cabin = 'ECONOMY';
export const STARTING_CURRENCY: Currency = 'USD';

/** The body of `POST /searches`, built field by field from a checked search. */
export function toRequest(search: Search): SearchRequest {
  const request = {
    origin: search.from,
    destination: search.to,
    departureDate: toIso(search.depart),
    passengers: {
      adults: search.passengers.adults,
      children: search.passengers.children,
      infants: search.passengers.infants,
    },
    cabin: search.cabin,
    currency: search.currency,
  };
  return search.return ? { ...request, returnDate: toIso(search.return) } : request;
}
