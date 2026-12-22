package com.skyroute.search.domain;

/** Why an offer of a provider was left out (BR3.3); also the {@code reason} label of the metric. */
public enum LeftOutReason {
    UNREADABLE,
    OFFER_ID,
    REPEATED_ID,
    PRICE,
    CURRENCY,
    BOOKING_TYPE,
    SLICES,
    SEGMENTS
}
