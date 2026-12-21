package com.skyroute.ignav.application;

import java.time.LocalDate;

/**
 * A C2 ProviderSearchRequest after validation.
 *
 * @param origin IATA code
 * @param destination IATA code
 * @param departureDate departure date
 * @param returnDate return date, {@code null} for one way
 * @param adults number of adults
 * @param children number of children
 * @param infants number of infants
 * @param cabin cabin class
 * @param preferredCurrency a hint; the provider may answer in its own currency
 */
public record ProviderSearchQuery(
        String origin,
        String destination,
        LocalDate departureDate,
        LocalDate returnDate,
        int adults,
        int children,
        int infants,
        String cabin,
        String preferredCurrency) {}
