package com.skyroute.search.application;

/**
 * What a provider call was, for the quota: one value per row of the settlement table in the security design. The
 * provider client must choose one for every call, so a new kind of failure cannot be left unclassified.
 */
public enum CallResult {
    /** The adapter says that it sent a real call, whatever came back: stays counted. */
    REAL,
    /** The adapter answered from its stand-in: given back. */
    SIMULATED,
    /** Connection refused, address not found or connect limit reached: given back, nothing was sent. */
    NEVER_SENT,
    /** An error answer of an adapter that sent no real call: given back, one failed call. */
    FAILED,
    /** Nobody can say whether a real call was sent, for example after a timeout: stays counted. */
    UNCERTAIN
}
