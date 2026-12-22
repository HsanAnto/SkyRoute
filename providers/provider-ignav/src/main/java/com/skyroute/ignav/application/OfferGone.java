package com.skyroute.ignav.application;

/** Ignav no longer knows the itinerary; the traveler has to search again (BR4.4). */
public record OfferGone() implements BookingLinkOutcome {}
