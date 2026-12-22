package com.skyroute.ignav.domain;

/** Why an itinerary did not become an offer (BR3.3, BR3.4, BR3.8). The names are the labels of the metric. */
public enum LeftOutReason {
    /** Not an object. */
    UNREADABLE,
    /** No token, or one that cannot be kept. */
    TOKEN,
    /** No amount above zero. */
    PRICE,
    CURRENCY,
    /** A round trip without the way back. */
    NO_RETURN,
    /** No flight in a direction, or more than four. */
    SEGMENTS,
    /** A flight without its carrier, number, airports or local times. */
    SEGMENT,
    /** No duration, and no UTC times to work it out. */
    DURATION,
    /** The same flights as another, cheaper itinerary. */
    REPEATED,
    /** More than 200 offers. */
    OVER_LIMIT
}
