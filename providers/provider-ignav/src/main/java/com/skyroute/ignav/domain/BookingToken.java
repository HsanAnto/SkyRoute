package com.skyroute.ignav.domain;

/**
 * Ignav's identifier of an itinerary, exactly as received, needed to ask for its booking link. Its text form hides it,
 * because it must not reach a log, a span or an error (BR1.5).
 */
public record BookingToken(String value) {

    public static final int MAX_LENGTH = 2048;

    public BookingToken {
        if (!isValid(value)) {
            throw new IllegalArgumentException("not a booking token");
        }
    }

    public static boolean isValid(String text) {
        return text != null
                && !text.isBlank()
                && text.length() <= MAX_LENGTH
                && text.chars().allMatch(c -> c >= ' ' && c <= '~');
    }

    @Override
    public String toString() {
        return "[hidden]";
    }
}
