package com.skyroute.search.domain;

import java.util.List;

/**
 * The answer to one search (C1).
 *
 * @param searchId new for every search
 * @param status {@code COMPLETE} or {@code PARTIAL}
 * @param providers one entry per active provider
 * @param offers may be empty; in {@link Offer#SHOWN_ORDER}
 */
public record SearchResult(String searchId, SearchStatus status, List<ProviderOutcome> providers, List<Offer> offers) {

    public SearchResult {
        providers = List.copyOf(providers);
        offers = List.copyOf(offers);
    }
}
