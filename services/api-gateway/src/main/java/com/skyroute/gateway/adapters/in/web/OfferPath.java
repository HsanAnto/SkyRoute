package com.skyroute.gateway.adapters.in.web;

import java.util.regex.Pattern;

/** The address of offer details. An offer ID is not written to errors, logs or spans (NFR15.1). */
public final class OfferPath {

    private static final Pattern ID = Pattern.compile("(/api/v1/offers)/.*");

    private OfferPath() {}

    /** The path without the offer ID, for the {@code instance} of a Problem, where braces are not allowed. */
    static String withoutId(String path) {
        return ID.matcher(path).replaceFirst("$1");
    }

    /** The address or path with the route {@code /api/v1/offers/{offerId}} in place of an offer ID and its query. */
    public static String hideId(String address) {
        return ID.matcher(address).replaceFirst("$1/{offerId}");
    }
}
