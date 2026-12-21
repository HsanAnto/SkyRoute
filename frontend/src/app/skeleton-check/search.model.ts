/** The parts of C1 (`contracts/openapi/public-search.yaml`) the skeleton check page uses. */

export interface Money {
  /** Decimal string, never a floating-point number. */
  readonly amount: string;
  readonly currency: string;
}

export interface Segment {
  readonly carrier: string;
  readonly flightNumber: string;
  readonly origin: string;
  readonly destination: string;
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
  readonly offerId: string;
  readonly provider: string;
  readonly itineraryKey: string;
  readonly price: Money;
  readonly bookingType: string;
  readonly bookingLink?: string;
  readonly slices: readonly Slice[];
}

export interface SearchResult {
  readonly searchId: string;
  readonly status: string;
  readonly offers: readonly Offer[];
}

export interface SearchRequest {
  readonly origin: string;
  readonly destination: string;
  readonly departureDate: string;
  readonly passengers: { readonly adults: number };
  readonly cabin: string;
  readonly currency: string;
}
