package com.skyroute.search.domain;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * What the provider needs to look up the booking link of one offer (C2). It stays between the services: the traveler
 * never sees it and its text form hides it, so that it cannot reach a log line or an error (NFR9.8).
 *
 * @param value 1 to 2048 printable ASCII characters
 */
public record BookingToken(String value) {

    private static final Pattern VALID = Pattern.compile("^[\\x20-\\x7E]{1,2048}$");

    public BookingToken {
        if (!isValid(value)) {
            throw new IllegalArgumentException("not a booking token");
        }
    }

    /** The token, or nothing when the text is absent or breaks the contract. */
    public static Optional<BookingToken> of(String text) {
        return isValid(text) ? Optional.of(new BookingToken(text)) : Optional.empty();
    }

    private static boolean isValid(String text) {
        return text != null && VALID.matcher(text).matches() && !text.isBlank();
    }

    @Override
    public String toString() {
        return "[hidden]";
    }
}
