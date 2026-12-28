package com.skyroute.gateway.domain;

import java.util.Optional;

/** How a search ended, as it is measured (BR7.3, BR7.4). */
public record SearchEnding(SearchSummary summary, boolean answered) {

    /** The gateway got no answer to pass on, or the browser left before its end. */
    public static final SearchEnding WITHOUT_ANSWER = new SearchEnding(SearchSummary.UNKNOWN, false);

    /**
     * An answer that was sent. search-service describes a search only on its {@code 200} and {@code 503}, so with any
     * other status the header says nothing.
     *
     * @return nothing for a {@code 4xx}: a refused request is no search
     */
    public static Optional<SearchEnding> withStatus(int status, SearchSummary received) {
        if (status >= 400 && status < 500) {
            return Optional.empty();
        }
        boolean described = status == 200 || status == 503;
        return Optional.of(new SearchEnding(described ? received : SearchSummary.UNKNOWN, status == 200));
    }
}
