package com.skyroute.search.domain;

import java.util.regex.Pattern;

/**
 * A commercial airport the traveler can choose.
 *
 * @param iataCode three uppercase letters
 * @param name airport name
 * @param city city, or the airport name when the dataset has none
 * @param country country name in English
 * @param size only used for ordering
 */
public record Airport(String iataCode, String name, String city, String country, Size size) {

    private static final Pattern CODE = Pattern.compile("^[A-Z]{3}$");

    /** Larger airports first. */
    public enum Size {
        LARGE,
        MEDIUM,
        SMALL
    }

    public Airport {
        if (iataCode == null || !CODE.matcher(iataCode).matches()) {
            throw new IllegalArgumentException("an airport code has three uppercase letters");
        }
        if (isBlank(name) || isBlank(city) || isBlank(country) || size == null) {
            throw new IllegalArgumentException("airport " + iataCode + " lacks a name, city, country or size");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
