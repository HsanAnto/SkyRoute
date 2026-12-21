package com.skyroute.search.domain;

import java.util.List;

/**
 * The C1 SearchResult answered by the stub search-service (BR3.3).
 *
 * @param searchId identifier of this search
 * @param status always {@code COMPLETE} in phase 0
 * @param providers one {@code IGNAV} status
 * @param offers the adapter's offers, in the order it returned them
 */
public record StubSearchResult(
        String searchId, SearchStatus status, List<ProviderStatus> providers, List<StubOffer> offers) {

    public StubSearchResult {
        if (searchId == null || searchId.isBlank()) {
            throw new IllegalArgumentException("searchId is required");
        }
        providers = List.copyOf(providers);
        offers = List.copyOf(offers);
    }

    /**
     * The adapter answered in time: status {@code COMPLETE} with one {@code IGNAV} status {@code OK} carrying the
     * offer count and the call latency.
     */
    public static StubSearchResult complete(String searchId, List<StubOffer> offers, long latencyMs) {
        if (latencyMs < 0) {
            throw new IllegalArgumentException("latency cannot be negative");
        }
        ProviderStatus ignav =
                new ProviderStatus(ProviderStatus.IGNAV, ProviderStatus.State.OK, offers.size(), latencyMs);
        return new StubSearchResult(searchId, SearchStatus.COMPLETE, List.of(ignav), offers);
    }
}
