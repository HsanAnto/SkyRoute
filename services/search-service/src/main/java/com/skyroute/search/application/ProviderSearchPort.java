package com.skyroute.search.application;

import com.skyroute.search.domain.SearchRequest;
import java.util.Optional;

/** The adapter of one provider. */
public interface ProviderSearchPort {

    /** Takes one of the places for calls at the same time, without waiting; nothing when all are taken. */
    Optional<CallPlace> takePlace();

    /** A place for one call. Closing it frees the place. */
    interface CallPlace extends AutoCloseable {

        /** Calls the provider once, within its time budget. Every failure is an answer, never an exception. */
        ProviderAnswer search(SearchRequest request, CallAuthorization authorization);

        @Override
        void close();
    }
}
