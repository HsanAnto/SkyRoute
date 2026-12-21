package com.skyroute.search.application;

import java.time.LocalDate;

/**
 * The search the skeleton page sends, already validated against C1 (entities.md StubSearchRequest).
 *
 * @param origin IATA code
 * @param destination IATA code
 * @param departureDate departure date
 * @param returnDate return date, {@code null} for one way
 * @param adults number of adults
 * @param children number of children
 * @param infants number of infants
 * @param cabin cabin class
 * @param currency requested currency
 */
public record StubSearchRequest(
        String origin,
        String destination,
        LocalDate departureDate,
        LocalDate returnDate,
        int adults,
        int children,
        int infants,
        String cabin,
        String currency) {}
