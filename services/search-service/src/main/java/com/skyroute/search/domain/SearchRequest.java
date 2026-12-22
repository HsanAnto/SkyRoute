package com.skyroute.search.domain;

import java.time.LocalDate;
import java.util.Objects;

/**
 * A valid search (C1). {@link SearchRequestValidator} is the way to get one from input.
 *
 * @param origin IATA code of a known airport
 * @param destination IATA code of another known airport
 * @param departureDate date of the first departure
 * @param returnDate date of the way back, {@code null} for one way
 * @param passengers who travels
 * @param cabin cabin
 * @param currency currency the prices are shown in
 */
public record SearchRequest(
        String origin,
        String destination,
        LocalDate departureDate,
        LocalDate returnDate,
        Passengers passengers,
        Cabin cabin,
        Currency currency) {

    public SearchRequest {
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(destination, "destination");
        Objects.requireNonNull(departureDate, "departureDate");
        Objects.requireNonNull(passengers, "passengers");
        Objects.requireNonNull(cabin, "cabin");
        Objects.requireNonNull(currency, "currency");
        if (origin.equals(destination)) {
            throw new IllegalArgumentException("origin and destination are equal");
        }
        if (returnDate != null && returnDate.isBefore(departureDate)) {
            throw new IllegalArgumentException("the return is before the departure");
        }
    }
}
