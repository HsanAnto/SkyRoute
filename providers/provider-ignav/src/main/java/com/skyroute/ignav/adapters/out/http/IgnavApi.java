package com.skyroute.ignav.adapters.out.http;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * Ignav request and answer shapes as the WireMock stand-in uses them. {@code docs/03-providers.md} does not give
 * Ignav's response shape; U3 replaces these with the real API's shapes from recorded responses.
 */
final class IgnavApi {

    private IgnavApi() {}

    /** Search request sent to Ignav. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record SearchRequest(
            String from,
            String to,
            String date,
            String returnDate,
            int adults,
            int children,
            int infants,
            String cabin,
            String currency) {}

    /** Search answer. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record SearchResponse(List<Flight> flights) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Flight(String id, Price price, String deepLink, Integer durationMinutes, List<Leg> legs) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Price(String total, String currency) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Leg(
            String airline,
            String airlineName,
            String flightNumber,
            String from,
            String to,
            String departure,
            String arrival,
            String aircraft) {}
}
