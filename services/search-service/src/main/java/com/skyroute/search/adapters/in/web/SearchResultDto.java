package com.skyroute.search.adapters.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.skyroute.search.domain.ProviderOutcome;
import com.skyroute.search.domain.SearchResult;
import com.skyroute.search.domain.SearchTags;
import java.util.List;

/** C1 SearchResult. The tags are absent when there are no offers. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SearchResultDto(
        String searchId, String status, List<ProviderStatusDto> providers, List<OfferDto> offers, TagsDto tags) {

    static SearchResultDto from(SearchResult result) {
        return new SearchResultDto(
                result.searchId(),
                result.status().name(),
                result.providers().stream().map(ProviderStatusDto::from).toList(),
                result.offers().stream().map(OfferDto::from).toList(),
                result.tags() == null ? null : TagsDto.from(result.tags()));
    }

    /** The offers that stand out; one offer can have several tags. */
    public record TagsDto(String best, String cheapest, String fastest) {
        static TagsDto from(SearchTags tags) {
            return new TagsDto(
                    tags.best().text(), tags.cheapest().text(), tags.fastest().text());
        }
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
