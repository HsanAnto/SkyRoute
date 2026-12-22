package com.skyroute.search.application;

/** The offer is no longer stored, was stored for other passengers, or is not known to its provider any more. */
public class OfferGoneException extends RuntimeException {

    public OfferGoneException() {
        super("the offer is no longer stored");
    }
}
