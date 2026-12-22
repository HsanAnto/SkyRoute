package com.skyroute.search.domain;

import java.util.List;

/**
 * An offer exactly as a provider sent it (C2), before any rule was checked. Every value may be {@code null}, which
 * also stands for a value of the wrong type.
 */
public record RawOffer(
        String providerOfferId,
        String amount,
        String currency,
        String bookingType,
        String bookingLink,
        String bookingToken,
        List<RawSlice> slices) {

    /** One direction of the trip as sent. The number of stops is not read: it follows from the segments. */
    public record RawSlice(String origin, String destination, Integer durationMinutes, List<RawSegment> segments) {}

    /** One flight as sent. */
    public record RawSegment(
            String carrier,
            String carrierName,
            String flightNumber,
            String origin,
            String destination,
            String departure,
            String arrival,
            String aircraft) {}
}
