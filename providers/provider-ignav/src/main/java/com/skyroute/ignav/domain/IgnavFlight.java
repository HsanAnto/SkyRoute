package com.skyroute.ignav.domain;

import java.util.List;

/**
 * One Ignav itinerary (one way) as the stand-in answers it.
 *
 * @param id Ignav's identifier of the itinerary
 * @param price the price
 * @param deepLink booking link on the provider's site
 * @param durationMinutes total duration
 * @param legs the flights in order
 */
public record IgnavFlight(String id, IgnavPrice price, String deepLink, int durationMinutes, List<IgnavLeg> legs) {}
