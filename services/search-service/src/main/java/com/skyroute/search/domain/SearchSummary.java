package com.skyroute.search.domain;

import java.util.List;

/** What kind of search was answered, for the measurement at the gateway (BR7.2). It has four values. */
public record SearchSummary(TripType tripType, Source source) {

    /** A return date makes a round trip. */
    public enum TripType {
        ONE_WAY,
        ROUND_TRIP
    }

    /** Whether the providers were called or every answer that can be stored came from the store. */
    public enum Source {
        LIVE,
        STORED
    }

    /**
     * @param active every active provider; one that is never stored does not count
     * @param outcomes one for each active provider
     */
    public static SearchSummary of(
            SearchRequest request, List<ProviderProfile> active, List<ProviderOutcome> outcomes) {
        List<Provider> storable = active.stream()
                .filter(ProviderProfile::stored)
                .map(ProviderProfile::provider)
                .toList();
        List<Provider> fromStore = outcomes.stream()
                .filter(ProviderOutcome::fromCache)
                .map(ProviderOutcome::provider)
                .toList();
        return new SearchSummary(
                request.returnDate() == null ? TripType.ONE_WAY : TripType.ROUND_TRIP,
                !storable.isEmpty() && fromStore.containsAll(storable) ? Source.STORED : Source.LIVE);
    }

    /** For example {@code ROUND_TRIP;LIVE}, the form agreed with the gateway (C8). */
    public String text() {
        return tripType + ";" + source;
    }
}
