package com.skyroute.ignav.application;

import com.skyroute.ignav.domain.LinkCandidate;
import java.util.List;

/**
 * Every link Ignav offers for one itinerary, in its order.
 *
 * @param currency the currency of the itinerary's price, or {@code null}
 */
public record LinkOptions(String currency, List<LinkCandidate> links) {

    public LinkOptions {
        links = List.copyOf(links);
    }
}
