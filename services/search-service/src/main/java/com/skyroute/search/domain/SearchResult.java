package com.skyroute.search.domain;

import java.util.List;

/**
 * The answer to one search (C1).
 *
 * @param searchId new for every search
 * @param status {@code COMPLETE} or {@code PARTIAL}
 * @param providers one entry for each active provider, always in the same order
 * @param offers may be empty; one for each flight, best first, see {@link BestScore#order}
 * @param tags the offers that stand out; {@code null} when there are no offers
 */
public record SearchResult(
        String searchId, SearchStatus status, List<ProviderOutcome> providers, List<Offer> offers, SearchTags tags) {

    public SearchResult {
        providers = List.copyOf(providers);
        offers = List.copyOf(offers);
    }
}
