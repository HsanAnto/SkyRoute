package com.skyroute.search.domain;

import java.util.List;

/**
 * One direction of a journey (C1 Slice).
 *
 * @param origin IATA airport code of the first departure
 * @param destination IATA airport code of the last arrival
 * @param durationMinutes total duration
 * @param stops number of stops
 * @param segments the flights, at least one
 */
public record Slice(String origin, String destination, int durationMinutes, int stops, List<Segment> segments) {

    public Slice {
        if (segments == null || segments.isEmpty()) {
            throw new IllegalArgumentException("a slice needs at least one segment");
        }
        if (durationMinutes < 0 || stops < 0) {
            throw new IllegalArgumentException("duration and stops cannot be negative");
        }
        segments = List.copyOf(segments);
    }
}
