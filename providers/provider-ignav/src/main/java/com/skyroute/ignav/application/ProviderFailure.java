package com.skyroute.ignav.application;

/**
 * The call failed.
 *
 * @param realCall whether a request was sent to the real Ignav, so the reserved call is used, whatever came back
 */
public record ProviderFailure(boolean realCall) implements SearchOutcome, BookingLinkOutcome {}
