package com.skyroute.ignav.application;

import com.skyroute.ignav.domain.SafeLink;

/**
 * The C2 BookingLinkResult of this adapter.
 *
 * @param realCall {@code true} only for a call to the real Ignav
 * @param link {@code null} when Ignav has no suitable link
 */
public record BookingLinkResult(boolean realCall, SafeLink link) implements BookingLinkOutcome {}
