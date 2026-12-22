package com.skyroute.search.application;

/** The text is not an offer ID of an active provider (BR7.3). The text itself is never part of the message. */
public class OfferNotFoundException extends RuntimeException {

    public OfferNotFoundException() {
        super("not an offer ID");
    }
}
