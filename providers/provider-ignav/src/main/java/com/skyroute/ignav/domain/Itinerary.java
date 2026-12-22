package com.skyroute.ignav.domain;

import java.math.BigDecimal;
import java.util.List;

/**
 * One itinerary as Ignav sent it, with only the fields an offer needs. Nothing is checked yet, so any of them can be
 * {@code null}; {@link ItineraryMapper} decides whether it can be used.
 *
 * @param token Ignav's identifier of the itinerary
 * @param amount the number with its exact digits
 * @param inbound {@code null} for one way
 */
public record Itinerary(String token, String cabin, BigDecimal amount, String currency, Leg outbound, Leg inbound) {

    /** One direction. */
    public record Leg(Integer durationMinutes, List<Flight> flights) {}

    /** One flight; the carrier is the marketing carrier. The local times have no zone. */
    public record Flight(
            String carrierCode,
            String carrierName,
            String flightNumber,
            String origin,
            String destination,
            String departureLocal,
            String arrivalLocal,
            String departureUtc,
            String arrivalUtc,
            String aircraft) {}

    /** Without the token. */
    @Override
    public String toString() {
        return "Itinerary[cabin=" + cabin + ", currency=" + currency + "]";
    }
}
