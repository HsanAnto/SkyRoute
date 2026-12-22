package com.skyroute.ignav.domain;

import java.time.LocalDateTime;
import java.util.List;

/**
 * One Ignav itinerary in the common model of C2. It has no booking link, because Ignav's search answer has none: the
 * link is asked for with the token.
 *
 * @param providerOfferId fingerprint of the flights, the same in every search (BR3.4)
 * @param slices one or two, outbound first
 */
public record ProviderOffer(String providerOfferId, Money price, BookingToken bookingToken, List<Slice> slices) {

    public ProviderOffer {
        slices = List.copyOf(slices);
    }

    /** One direction of the trip. */
    public record Slice(int durationMinutes, List<Segment> segments) {

        public Slice {
            segments = List.copyOf(segments);
        }

        public String origin() {
            return segments.getFirst().origin();
        }

        public String destination() {
            return segments.getLast().destination();
        }

        public int stops() {
            return segments.size() - 1;
        }
    }

    /**
     * One flight.
     *
     * @param carrierName {@code null} when unknown
     * @param departure local time of the airport
     * @param aircraft {@code null} when unknown
     */
    public record Segment(
            String carrier,
            String carrierName,
            String flightNumber,
            String origin,
            String destination,
            LocalDateTime departure,
            LocalDateTime arrival,
            String aircraft) {}
}
