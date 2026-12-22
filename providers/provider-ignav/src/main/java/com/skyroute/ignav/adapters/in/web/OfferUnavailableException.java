package com.skyroute.ignav.adapters.in.web;

/** Ignav no longer knows the offer; becomes a {@code 410}. */
class OfferUnavailableException extends RuntimeException {

    OfferUnavailableException() {
        super("offer unavailable", null, false, false);
    }
}
