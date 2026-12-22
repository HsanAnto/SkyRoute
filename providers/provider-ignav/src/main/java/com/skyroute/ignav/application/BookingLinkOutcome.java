package com.skyroute.ignav.application;

/** What a link lookup answers. */
public sealed interface BookingLinkOutcome permits BookingLinkResult, OfferGone, ProviderFailure {}
