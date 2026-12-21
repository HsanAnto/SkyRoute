package com.skyroute.ignav.domain;

/**
 * Price of an Ignav itinerary as received: the total as a decimal string and its currency.
 *
 * @param total decimal string, for example {@code "1000.00"}
 * @param currency ISO 4217 code
 */
public record IgnavPrice(String total, String currency) {}
