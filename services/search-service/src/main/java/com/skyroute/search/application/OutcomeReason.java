package com.skyroute.search.application;

/** Why a provider gave no offers. For the logs only, never for the browser (BR3.2). */
public enum OutcomeReason {
    NOT_REACHABLE,
    TIMEOUT,
    CONNECTION_LOST,
    ERROR_ANSWER,
    TOO_LARGE,
    UNREADABLE,
    OTHER_PROVIDER,
    NO_USABLE_OFFER,
    TOO_MANY_CALLS,
    STORE_UNAVAILABLE,
    LIFETIME_LIMIT,
    MONTH_LIMIT,
    DAY_LIMIT,
    FAILED_CALLS_LIMIT
}
