package com.skyroute.search.application;

/** Why a provider gave no offers. For the logs only, never for the browser (U2 BR3.2). */
public enum OutcomeReason {
    /** Refused, unknown address or not connected in time: nothing was sent. */
    NOT_REACHABLE(Circuit.FAILED, true),
    CONNECTION_LOST(Circuit.FAILED, true),
    /** An answer {@code 5xx}. */
    SERVER_ERROR(Circuit.FAILED, true),
    TIMEOUT(Circuit.FAILED, false),
    TOO_LARGE(Circuit.FAILED, false),
    /** Not an answer of the contract; an answer {@code 3xx} is one of them. */
    UNREADABLE(Circuit.FAILED, false),
    OTHER_PROVIDER(Circuit.FAILED, false),
    NO_USABLE_OFFER(Circuit.FAILED, false),
    /** An answer {@code 4xx}: the provider works and refused this one search. */
    REFUSED(Circuit.NOT_COUNTED, false),
    /** The search was stopped while the provider was asked. */
    STOPPED(Circuit.NOT_COUNTED, false),
    /** An error of this service. */
    UNEXPECTED(Circuit.NOT_COUNTED, false),
    CIRCUIT_OPEN(Circuit.NOT_COUNTED, false),
    TOO_MANY_CALLS(Circuit.NOT_COUNTED, false),
    STORE_UNAVAILABLE(Circuit.NOT_COUNTED, false),
    LIFETIME_LIMIT(Circuit.NOT_COUNTED, false),
    MONTH_LIMIT(Circuit.NOT_COUNTED, false),
    DAY_LIMIT(Circuit.NOT_COUNTED, false),
    FAILED_CALLS_LIMIT(Circuit.NOT_COUNTED, false);

    private enum Circuit {
        FAILED,
        NOT_COUNTED
    }

    private final Circuit circuit;
    private final boolean repeatedWhenFast;

    OutcomeReason(Circuit circuit, boolean repeatedWhenFast) {
        this.circuit = circuit;
        this.repeatedWhenFast = repeatedWhenFast;
    }

    /** Whether it says that the provider has a problem (BR2.4). */
    boolean countsForTheCircuit() {
        return circuit == Circuit.FAILED;
    }

    /** Whether a second call may help, when the failure came fast (BR1.4). */
    boolean repeatedWhenFast() {
        return repeatedWhenFast;
    }
}
