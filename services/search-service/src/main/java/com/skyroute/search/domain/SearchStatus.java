package com.skyroute.search.domain;

import java.util.Collection;
import java.util.Optional;

/** Status of a search result (BR3.4). */
public enum SearchStatus {
    /** Every active provider answered. */
    COMPLETE,
    /** Some provider answered, or all were skipped because of their quota. */
    PARTIAL;

    /** The status for these outcomes; nothing when no provider could answer and not all were skipped. */
    public static Optional<SearchStatus> of(Collection<ProviderStatus> outcomes) {
        if (outcomes.isEmpty()) {
            return Optional.empty();
        }
        if (outcomes.stream().allMatch(ProviderStatus.OK::equals)) {
            return Optional.of(COMPLETE);
        }
        if (outcomes.contains(ProviderStatus.OK) || outcomes.stream().allMatch(ProviderStatus.SKIPPED_QUOTA::equals)) {
            return Optional.of(PARTIAL);
        }
        return Optional.empty();
    }
}
