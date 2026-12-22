package com.skyroute.search.domain;

import java.util.List;
import java.util.stream.Stream;

/** Names the same flights across providers: carrier, flight number and departure of every segment, in order. */
final class ItineraryKey {

    private ItineraryKey() {}

    static String of(List<Slice> slices) {
        return Fingerprint.of(slices.stream()
                .flatMap(slice -> slice.segments().stream())
                .flatMap(segment -> Stream.of(
                        segment.carrier(),
                        segment.flightNumber(),
                        segment.departure().toString()))
                .toList());
    }
}
