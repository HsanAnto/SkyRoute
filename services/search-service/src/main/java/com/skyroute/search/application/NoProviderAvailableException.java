package com.skyroute.search.application;

import com.skyroute.search.domain.SearchSummary;
import java.util.Optional;

/** No provider answered the search or the link lookup, for another reason than its quota (BR3.4 of U2, BR5.7). */
public class NoProviderAvailableException extends RuntimeException {

    private final transient SearchSummary summary;

    public NoProviderAvailableException() {
        this(null);
    }

    /** @param summary what kind of search it was, or {@code null} when it was no search */
    public NoProviderAvailableException(SearchSummary summary) {
        super("no provider answered");
        this.summary = summary;
    }

    /** For the measurement at the gateway (BR7.2). */
    public Optional<SearchSummary> summary() {
        return Optional.ofNullable(summary);
    }
}
