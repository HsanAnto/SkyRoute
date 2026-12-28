package com.skyroute.gateway.domain;

import java.util.List;

/**
 * What search-service says about a search in the header {@code X-Search-Summary} (C8, BR7.2): one of four agreed texts.
 * Anything else is unknown (BR7.4), and the received text is kept nowhere, so it can be neither logged nor a label.
 */
public enum SearchSummary {
    ONE_WAY_LIVE(TripType.ONE_WAY, Source.LIVE),
    ONE_WAY_STORED(TripType.ONE_WAY, Source.STORED),
    ROUND_TRIP_LIVE(TripType.ROUND_TRIP, Source.LIVE),
    ROUND_TRIP_STORED(TripType.ROUND_TRIP, Source.STORED),
    UNKNOWN(TripType.UNKNOWN, Source.UNKNOWN);

    /** The kind of trip that was searched. */
    public enum TripType {
        ONE_WAY,
        ROUND_TRIP,
        UNKNOWN
    }

    /** Whether the providers were asked or the answer came from stored results. */
    public enum Source {
        LIVE,
        STORED,
        UNKNOWN
    }

    private final TripType tripType;
    private final Source source;

    SearchSummary(TripType tripType, Source source) {
        this.tripType = tripType;
        this.source = source;
    }

    /** @param headerValues every value of the header, or {@code null} when it is missing */
    public static SearchSummary of(List<String> headerValues) {
        if (headerValues == null || headerValues.size() != 1) {
            return UNKNOWN;
        }
        return switch (headerValues.getFirst()) {
            case "ONE_WAY;LIVE" -> ONE_WAY_LIVE;
            case "ONE_WAY;STORED" -> ONE_WAY_STORED;
            case "ROUND_TRIP;LIVE" -> ROUND_TRIP_LIVE;
            case "ROUND_TRIP;STORED" -> ROUND_TRIP_STORED;
            case null, default -> UNKNOWN;
        };
    }

    public TripType tripType() {
        return tripType;
    }

    public Source source() {
        return source;
    }
}
