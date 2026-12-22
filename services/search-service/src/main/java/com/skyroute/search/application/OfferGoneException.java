package com.skyroute.search.application;

/** The offer is no longer stored, or was stored for other passengers (BR7.2). */
public class OfferGoneException extends RuntimeException {

    public OfferGoneException() {
        super("the offer is no longer stored");
    }
}
