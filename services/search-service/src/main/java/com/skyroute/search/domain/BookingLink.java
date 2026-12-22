package com.skyroute.search.domain;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Optional;

/**
 * Address of the provider's booking page. Only an absolute {@code https} address with a host and without user
 * information exists as a link, so that a provider cannot place a script address on the page (NFR9.6). Its text form
 * hides it, because a link can identify the traveler's search (NFR15.1).
 *
 * @param value the address as the provider sent it
 */
public record BookingLink(String value) {

    public BookingLink {
        if (!isSafe(value)) {
            throw new IllegalArgumentException("not a secure web address");
        }
    }

    /** The link, or nothing when the text is absent or not a secure web address. */
    public static Optional<BookingLink> of(String text) {
        return isSafe(text) ? Optional.of(new BookingLink(text)) : Optional.empty();
    }

    private static boolean isSafe(String text) {
        if (text == null) {
            return false;
        }
        try {
            URI uri = new URI(text);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getRawUserInfo() == null;
        } catch (URISyntaxException e) {
            return false;
        }
    }

    @Override
    public String toString() {
        return "[hidden]";
    }
}
