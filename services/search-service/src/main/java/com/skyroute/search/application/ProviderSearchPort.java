package com.skyroute.search.application;

import com.skyroute.search.domain.BookingToken;
import com.skyroute.search.domain.SearchRequest;
import java.util.Optional;

/** The adapter of one provider. Searches and link lookups share its places and need the same authorization. */
public interface ProviderSearchPort {

    /** Takes one of the places for calls at the same time, without waiting; nothing when all are taken. */
    Optional<CallPlace> takePlace();

    /** A place for one call. Closing it frees the place. */
    interface CallPlace extends AutoCloseable {

        /** Calls the provider once, within its time budget. Every failure is an answer, never an exception. */
        ProviderAnswer search(SearchRequest request, CallAuthorization authorization);

        /**
         * Asks the provider once for the booking link of an offer, within the time budget of links. Every failure is
         * an answer, never an exception.
         *
         * @param slices directions of the trip; the link must cover all of them
         */
        LinkLookup bookingLink(BookingToken token, int slices, CallAuthorization authorization);

        @Override
        void close();
    }
}
