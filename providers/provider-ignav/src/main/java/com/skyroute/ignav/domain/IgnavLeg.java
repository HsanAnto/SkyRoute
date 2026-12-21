package com.skyroute.ignav.domain;

/**
 * One flight of an Ignav itinerary, as the WireMock stand-in shapes it (plan assumption: U3 replaces it with
 * recorded real responses).
 *
 * @param airline IATA carrier code
 * @param airlineName carrier name, optional
 * @param flightNumber flight number including the carrier code
 * @param from IATA airport code
 * @param to IATA airport code
 * @param departure local departure time, for example {@code 2027-01-20T15:35}
 * @param arrival local arrival time
 * @param aircraft aircraft type, optional
 */
public record IgnavLeg(
        String airline,
        String airlineName,
        String flightNumber,
        String from,
        String to,
        String departure,
        String arrival,
        String aircraft) {}
