package com.skyroute.search.domain;

/**
 * One flight of a slice (C1 Segment). Times are airport local times such as {@code 2027-03-10T15:35}.
 *
 * @param carrier IATA carrier code
 * @param carrierName carrier name, optional
 * @param flightNumber flight number including the carrier code
 * @param origin IATA airport code
 * @param destination IATA airport code
 * @param departure local departure time
 * @param arrival local arrival time
 * @param aircraft aircraft type, optional
 */
public record Segment(
        String carrier,
        String carrierName,
        String flightNumber,
        String origin,
        String destination,
        String departure,
        String arrival,
        String aircraft) {

    public Segment {
        requireText(carrier, "carrier");
        requireText(flightNumber, "flightNumber");
        requireText(origin, "origin");
        requireText(destination, "destination");
        requireText(departure, "departure");
        requireText(arrival, "arrival");
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " is required");
        }
    }
}
