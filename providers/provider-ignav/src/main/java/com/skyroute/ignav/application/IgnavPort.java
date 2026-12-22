package com.skyroute.ignav.application;

import com.skyroute.ignav.domain.BookingToken;
import com.skyroute.ignav.domain.Itinerary;
import java.util.List;
import java.util.function.Function;

/** The two things asked of Ignav, each with exactly one call. Neither throws when the call fails. */
public interface IgnavPort {

    /**
     * @param map called for each itinerary while the answer is being read, so that the whole answer is never in memory;
     *     its argument is {@code null} for an element that is not an itinerary
     */
    <T> IgnavAnswer<List<T>> search(ProviderSearchQuery query, Function<Itinerary, T> map);

    IgnavAnswer<LinkOptions> bookingLinks(BookingToken token);
}
