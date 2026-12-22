package com.skyroute.ignav.application;

/**
 * The error codes of Ignav that change what we answer. Any other text of an error answer is not kept, because it could
 * repeat what was sent (BR3.6).
 */
public enum IgnavCode {
    ROUTE_NOT_FOUND,
    UNSUPPORTED_SEARCH,
    ITINERARY_NOT_FOUND,
    IGNAV_ID_NOT_FOUND,
    UNKNOWN
}
