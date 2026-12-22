package com.skyroute.search.domain;

/** An offer breaks a constraint of {@link ProviderOffer}, {@link Slice} or {@link Segment}. */
public class InvalidOfferException extends IllegalArgumentException {

    private final LeftOutReason reason;

    public InvalidOfferException(LeftOutReason reason) {
        super("invalid offer: " + reason);
        this.reason = reason;
    }

    public LeftOutReason reason() {
        return reason;
    }
}
