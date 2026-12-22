package com.skyroute.search.domain;

import java.util.List;

/**
 * Identifies equal searches for one provider (BR4.2): every field takes part, currency included.
 *
 * @param provider the provider
 * @param request the search
 */
public record SearchKey(Provider provider, SearchRequest request) {

    private static final String ONE_WAY = "-";

    /** The same text for equal searches and another one when any field differs. */
    public String fingerprint() {
        return Fingerprint.of(List.of(
                provider.name(),
                request.origin(),
                request.destination(),
                request.departureDate().toString(),
                request.returnDate() == null ? ONE_WAY : request.returnDate().toString(),
                Integer.toString(request.passengers().adults()),
                Integer.toString(request.passengers().children()),
                Integer.toString(request.passengers().infants()),
                request.cabin().name(),
                request.currency().name()));
    }
}
