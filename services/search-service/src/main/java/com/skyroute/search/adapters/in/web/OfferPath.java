package com.skyroute.search.adapters.in.web;

/** The address of offer details. An offer ID is not written to errors, logs or spans (NFR15.1). */
final class OfferPath {

    static final String COLLECTION = "/api/v1/offers";
    static final String ROUTE = COLLECTION + "/{offerId}";

    private OfferPath() {}

    /** The replacement when the path is below {@code /api/v1/offers}, otherwise the path itself. */
    static String hideId(String path, String replacement) {
        return path.startsWith(COLLECTION + "/") ? replacement : path;
    }
}
