import { Offer, Segment, Slice } from '../app/shared/search/search.model';

// Invented answers of the API for the tests. Each kind is checked against the contract in contract.spec.ts.

export const CORRELATION_ID = '7f3c2a10-5b4e-4d2f-9a61-0c8e5d3b2e21';
export const LINK = 'https://www.example.com/iberia/book?ref=test';

export const BOGOTA = {
  iataCode: 'BOG',
  name: 'El Dorado',
  city: 'Bogota',
  country: 'Colombia',
};
export const MADRID = {
  iataCode: 'MAD',
  name: 'Barajas',
  city: 'Madrid',
  country: 'Spain',
};

export function aSegment(change: Partial<Segment> = {}): Segment {
  return {
    carrier: 'IB',
    carrierName: 'Iberia',
    flightNumber: 'IB6586',
    origin: 'BOG',
    destination: 'MAD',
    departure: '2027-03-10T15:35',
    arrival: '2027-03-11T07:45',
    ...change,
  };
}

export function aSlice(change: Partial<Slice> = {}): Slice {
  return {
    origin: 'BOG',
    destination: 'MAD',
    durationMinutes: 610,
    stops: 0,
    segments: [aSegment()],
    ...change,
  };
}

/** The way back: Madrid to Bogota on the same day. */
export function aSliceBack(): Slice {
  return aSlice({
    origin: 'MAD',
    destination: 'BOG',
    durationMinutes: 635,
    segments: [
      aSegment({
        flightNumber: 'IB6585',
        origin: 'MAD',
        destination: 'BOG',
        departure: '2027-03-24T12:30',
        arrival: '2027-03-24T16:05',
      }),
    ],
  });
}

/** A one-way offer whose link is asked for with a press. */
export function anOffer(change: Partial<Offer> = {}): Offer {
  const offer = {
    offerId: 'offer-1',
    provider: 'IGNAV',
    itineraryKey: 'key-1',
    price: { amount: '1250.00', currency: 'USD' },
    approximatePrice: false,
    bookingType: 'REDIRECT',
    bookingLinkOnRequest: true,
    slices: [aSlice()],
    ...change,
  };
  return offer;
}

/** `count` offers that differ in ID and price, cheapest first. */
export function offers(count: number): Offer[] {
  return Array.from({ length: count }, (_, i) =>
    anOffer({ offerId: `offer-${i + 1}`, price: { amount: `${500 + i}.00`, currency: 'USD' } }),
  );
}

export function aResult(found: readonly unknown[], status = 'OK') {
  return {
    searchId: 'search-1',
    status: status === 'OK' ? 'COMPLETE' : 'PARTIAL',
    providers: [{ provider: 'IGNAV', status, offers: found.length, fromCache: false }],
    offers: found,
  };
}

export function aProblem(status: number, type: string, fields?: readonly string[]) {
  return {
    type,
    title: 'Problem',
    status,
    correlationId: CORRELATION_ID,
    ...(fields ? { errors: fields.map((field) => ({ field, message: 'is not valid' })) } : {}),
  };
}
