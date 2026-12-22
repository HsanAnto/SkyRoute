package com.skyroute.search.application;

/**
 * What a provider call was, for the quota: one value per row of the settlement table in the security design. The
 * provider client must choose one for every call, so a new kind of failure cannot be left unclassified.
 */
public enum CallResult {
    /** Successful real call: stays counted. */
    SUCCESSFUL_REAL,
    /** The adapter answered from its stand-in: given back. */
    SIMULATED,
    /** Connection refused, address not found or connect limit reached: given back, nothing was charged. */
    NEVER_SENT,
    /** Timeout, lost connection, error answer or answer too large: given back and counted as a failed call. */
    FAILED,
    /** A success answer that does not say what the call was: stays counted, because it may have been real. */
    UNCERTAIN
}
