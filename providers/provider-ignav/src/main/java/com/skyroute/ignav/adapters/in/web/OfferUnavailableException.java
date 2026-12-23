package com.skyroute.ignav.adapters.in.web;

/** Ignav no longer knows the offer; becomes a {@code 410}. */
class OfferUnavailableException extends RuntimeException {

    private final boolean realCall;

    /** @param realCall whether the {@code 410} says {@code realCall: true}, so that search-service keeps the call */
    OfferUnavailableException(boolean realCall) {
        super("offer unavailable", null, false, false);
        this.realCall = realCall;
    }

    boolean realCall() {
        return realCall;
    }
}
