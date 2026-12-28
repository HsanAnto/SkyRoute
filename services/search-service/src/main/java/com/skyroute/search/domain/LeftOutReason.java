package com.skyroute.search.domain;

/** Why an offer of a provider was left out (U2 BR3.3, NFR16.3, BR4.3); also the {@code reason} label of the metric. */
public enum LeftOutReason {
    UNREADABLE,
    OFFER_ID,
    REPEATED_ID,
    PRICE,
    CURRENCY,
    BOOKING_TYPE,
    SLICES,
    SEGMENTS,
    /** Usable, but 200 cheaper ones of the same provider stay. */
    OVER_LIMIT,
    /** The same provider sells the same flights cheaper. */
    SAME_FLIGHT
}
