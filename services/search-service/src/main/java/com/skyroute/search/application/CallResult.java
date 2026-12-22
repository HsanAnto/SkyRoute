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
    /** Error answer, or no answer before the time limit or the loss of the connection: given back, one failed call. */
    FAILED,
    /** A success answer that does not say what the call was, or was not read whole: stays counted, it may be real. */
    UNCERTAIN
}
