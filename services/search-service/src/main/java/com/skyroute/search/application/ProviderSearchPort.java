package com.skyroute.search.application;

import com.skyroute.search.domain.BookingToken;
import com.skyroute.search.domain.Passengers;
import com.skyroute.search.domain.SearchRequest;
import java.time.Duration;
import java.util.Optional;

/**
 * The adapter of one provider. Searches, link lookups and live checks share its places, and each call needs its own
 * authorization. Every failure is an answer, never an exception.
 */
public interface ProviderSearchPort {

    /** Takes one of the places for calls at the same time, without waiting; nothing when all are taken. */
    Optional<CallPlace> takePlace();

    /** A place for one call at a time. Closing it frees the place. */
    interface CallPlace extends AutoCloseable {

        /** @param limit time for the whole call, connecting included; it is cancelled when it is over */
        ProviderAnswer search(SearchRequest request, CallAuthorization authorization, Duration limit);

        /**
         * Asks the provider once for the booking link of an offer.
         *
         * @param slices directions of the trip; the link must cover all of them
         */
        LinkLookup bookingLink(BookingToken token, int slices, CallAuthorization authorization, Duration limit);

        /**
         * Asks the provider once for one of its offers as it is now (BR8.1).
         *
         * @param providerOfferId from an {@link com.skyroute.search.domain.OfferId}, so its form is already checked
         */
        LiveCheck liveOffer(
                String providerOfferId, Passengers passengers, CallAuthorization authorization, Duration limit);

        @Override
        void close();
    }
}
