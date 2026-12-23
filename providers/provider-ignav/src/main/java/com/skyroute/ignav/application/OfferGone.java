package com.skyroute.ignav.application;

/**
 * Ignav no longer knows the itinerary; the traveler has to search again (BR4.4).
 *
 * @param realCall whether the real Ignav was asked, so the reserved call is used
 */
public record OfferGone(boolean realCall) implements BookingLinkOutcome {}
