package com.skyroute.search.adapters.in.web;

import com.skyroute.search.domain.ProviderOutcome;
import com.skyroute.search.domain.SearchResult;
import java.util.List;

/** C1 SearchResult. The fields of phase 2 ({@code tags}, {@code alsoAvailableAt}) are absent. */
public record SearchResultDto(
        String searchId, String status, List<ProviderStatusDto> providers, List<OfferDto> offers) {

    static SearchResultDto from(SearchResult result) {
        return new SearchResultDto(
                result.searchId(),
                result.status().name(),
                result.providers().stream().map(ProviderStatusDto::from).toList(),
                result.offers().stream().map(OfferDto::from).toList());
    }

    /** C1 ProviderStatus. */
    public record ProviderStatusDto(String provider, String status, int offers, boolean fromCache, long latencyMs) {
        static ProviderStatusDto from(ProviderOutcome outcome) {
            return new ProviderStatusDto(
                    outcome.provider().name(),
                    outcome.status().name(),
                    outcome.offers(),
                    outcome.fromCache(),
                    outcome.latencyMs());
        }
    }
}
