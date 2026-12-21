package com.skyroute.search.adapters.out.http;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** C2 shapes as search-service sends and reads them. Unknown fields are ignored (contract ownership rules). */
final class ProviderContract {

    private ProviderContract() {}

    /** C2 ProviderSearchRequest. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ProviderSearchRequest(
            String origin,
            String destination,
            String departureDate,
            String returnDate,
            Passengers passengers,
            String cabin,
            String preferredCurrency) {}

    record Passengers(int adults, int children, int infants) {}

    /** C2 ProviderSearchResult. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ProviderSearchResult(String provider, Boolean realCall, List<ProviderOffer> offers) {}

    /** C2 ProviderOffer. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ProviderOffer(
            String providerOfferId, Money price, String bookingType, String bookingLink, List<Slice> slices) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Money(String amount, String currency) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Slice(String origin, String destination, Integer durationMinutes, Integer stops, List<Segment> segments) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Segment(
            String carrier,
            String carrierName,
            String flightNumber,
            String origin,
            String destination,
            String departure,
            String arrival,
            String aircraft) {}
}
