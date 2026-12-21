package com.skyroute.search.application;

import com.skyroute.search.domain.StubOffer;
import com.skyroute.search.domain.StubSearchResult;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Phase 0 stub search (BR3.3, BR3.4): calls the one provider adapter once and wraps its offers in a {@code COMPLETE}
 * result. If the adapter fails or is too slow the search fails as a whole; the real fan-out with partial results
 * replaces this in phase 1.
 */
public final class SearchUseCase {

    private final ProviderSearchPort ignav;
    private final Clock clock;
    private final Supplier<String> searchIds;

    public SearchUseCase(ProviderSearchPort ignav, Clock clock, Supplier<String> searchIds) {
        this.ignav = Objects.requireNonNull(ignav);
        this.clock = Objects.requireNonNull(clock);
        this.searchIds = Objects.requireNonNull(searchIds);
    }

    /**
     * @throws NoProviderAvailableException when the adapter call fails or times out
     */
    public StubSearchResult search(StubSearchRequest request) {
        Instant started = clock.instant();
        List<StubOffer> offers;
        try {
            offers = ignav.search(request);
        } catch (ProviderUnavailableException e) {
            throw new NoProviderAvailableException("No provider answered: " + e.provider() + " " + e.reason(), e);
        }
        long latencyMs = Math.max(0, Duration.between(started, clock.instant()).toMillis());
        return StubSearchResult.complete(searchIds.get(), offers, latencyMs);
    }
}
