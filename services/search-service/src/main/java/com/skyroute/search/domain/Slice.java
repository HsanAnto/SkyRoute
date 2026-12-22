package com.skyroute.search.domain;

import java.util.List;

/**
 * One direction of a journey (C1 Slice).
 *
 * @param origin IATA airport code of the first departure
 * @param destination IATA airport code of the last arrival
 * @param durationMinutes total duration, at least 1
 * @param segments the flights, at least one
 */
public record Slice(String origin, String destination, int durationMinutes, List<Segment> segments) {

    public Slice {
        if (origin == null || origin.isBlank() || destination == null || destination.isBlank() || durationMinutes < 1) {
            throw new InvalidOfferException(LeftOutReason.SLICES);
        }
        if (segments == null || segments.isEmpty()) {
            throw new InvalidOfferException(LeftOutReason.SEGMENTS);
        }
        segments = List.copyOf(segments);
    }

    public int stops() {
        return segments.size() - 1;
    }
}
