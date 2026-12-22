package com.skyroute.gateway.adapters.in.web;

import java.util.regex.Pattern;

/**
 * The addresses that hold something private. An offer ID (NFR15.1) and the text a traveler typed to find an airport
 * (NFR15.2) are not written to errors, logs or spans.
 */
public final class OfferPath {

    private static final Pattern ID = Pattern.compile("(/api/v1/offers)/.*");

    private static final Pattern AIRPORTS_QUERY = Pattern.compile("(/api/v1/airports[^?]*)\\?.*");

    private static final Pattern AIRPORTS = Pattern.compile("/api/v1/airports/?");

    private OfferPath() {}

    /** Whether the address of a request with this path can hold an offer ID or typed text. */
    static boolean isPrivate(String path) {
        return ID.matcher(path).matches() || AIRPORTS.matcher(path).matches();
    }

    /** The path without the offer ID, for the {@code instance} of a Problem, where braces are not allowed. */
    static String withoutId(String path) {
        return ID.matcher(path).replaceFirst("$1");
    }

    /** The address or path with the route {@code /api/v1/offers/{offerId}} in place of an offer ID and its query. */
    public static String hideId(String address) {
        return ID.matcher(address).replaceFirst("$1/{offerId}");
    }

    /** The address or path as a span may show it: no offer ID, and airports without their query. */
    public static String forTraces(String address) {
        return AIRPORTS_QUERY.matcher(hideId(address)).replaceFirst("$1");
    }
}
