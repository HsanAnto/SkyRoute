package com.skyroute.ignav.application;

/**
 * How a call to Ignav ended. The answer, the log line and the metric all come from this one value (NFR4.1). The names
 * are the labels of the metric.
 */
public enum CallResult {
    /** Something usable. */
    SUCCESS,
    /** Ignav has nothing to sell, or no suitable link. */
    EMPTY,
    /** Ignav no longer knows the itinerary; only for a link. */
    GONE,
    /** A success status whose content cannot be used. */
    UNREADABLE,
    /** A refused key, a billing stop or a spending limit: only the owner of the Ignav account can solve it. */
    OWNER_NEEDED,
    /** Any other status, a redirect included. */
    REFUSED,
    /** No status within the time limit. */
    TIMEOUT,
    /** The connection was lost after the request was sent and before a status. */
    CONNECTION_LOST,
    /** No connection: Ignav received nothing. The only failure that does not use the allowance. */
    UNREACHABLE;

    /** Whether the call did its work, also when Ignav had nothing to give. */
    public boolean isAnswered() {
        return this == SUCCESS || this == EMPTY || this == GONE;
    }

    static CallResult ofError(Operation operation, int status, IgnavCode code) {
        return switch (status) {
            case 401, 402, 403, 429 -> OWNER_NEEDED;
            case 404 -> {
                if (operation == Operation.SEARCH) {
                    yield code == IgnavCode.ROUTE_NOT_FOUND ? EMPTY : REFUSED;
                }
                yield switch (code) {
                    case ITINERARY_NOT_FOUND -> EMPTY;
                    case IGNAV_ID_NOT_FOUND -> GONE;
                    default -> REFUSED;
                };
            }
            case 424 -> operation == Operation.SEARCH && code == IgnavCode.UNSUPPORTED_SEARCH ? EMPTY : REFUSED;
            default -> REFUSED;
        };
    }
}
