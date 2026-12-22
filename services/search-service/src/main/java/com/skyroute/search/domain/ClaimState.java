package com.skyroute.search.domain;

/** Where the lookup of one booking link is, for the presses that wait for it (BR5.3). */
public enum ClaimState {
    /** One press is looking the link up. */
    RUNNING,
    /** The provider had reached one of its usage limits. */
    PAUSED,
    /** The provider no longer knows the offer. */
    GONE,
    /** The lookup failed. */
    FAILED,
    /** It ended before any call: no reservation could be made, or too many calls were running. */
    NOT_STARTED
}
