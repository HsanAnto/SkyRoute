package com.skyroute.search.domain;

import java.time.LocalDateTime;

/**
 * One flight of a slice (C1 Segment).
 *
 * @param carrier IATA carrier code
 * @param carrierName carrier name, optional
 * @param flightNumber flight number including the carrier code
 * @param origin IATA airport code
 * @param destination IATA airport code
 * @param departure local time of the departure airport
 * @param arrival local time of the arrival airport; may read earlier than the departure across time zones
 * @param aircraft aircraft type, optional
 */
public record Segment(
        String carrier,
        String carrierName,
        String flightNumber,
        String origin,
        String destination,
        LocalDateTime departure,
        LocalDateTime arrival,
        String aircraft) {

    public Segment {
        if (isBlank(carrier)
                || isBlank(flightNumber)
                || isBlank(origin)
                || isBlank(destination)
                || departure == null
                || arrival == null) {
            throw new InvalidOfferException(LeftOutReason.SEGMENTS);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
