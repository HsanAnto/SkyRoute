package com.skyroute.ignav.application;

/**
 * The call failed.
 *
 * @param charged whether the real Ignav had already answered with success, so the reserved call is used (BR3.7)
 */
public record ProviderFailure(boolean charged) implements SearchOutcome, BookingLinkOutcome {}
