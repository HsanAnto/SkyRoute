package com.skyroute.ignav.domain;

import java.util.Set;

/**
 * One booking link Ignav offers for an itinerary, not checked yet.
 *
 * @param legs directions covered by one purchase
 * @param seller {@code null} when Ignav does not say who sells
 * @param precision {@code null} when Ignav does not say where the link leads
 * @param price {@code null} when absent or not usable
 * @param address may come without a scheme
 */
public record LinkCandidate(Set<Direction> legs, Seller seller, Precision precision, Money price, String address) {

    public enum Direction {
        OUTBOUND,
        INBOUND
    }

    public enum Seller {
        AIRLINE,
        AGENCY
    }

    public enum Precision {
        EXACT_FLIGHT,
        SEARCH_RESULTS
    }

    public LinkCandidate {
        legs = Set.copyOf(legs);
    }

    /** Without the address. */
    @Override
    public String toString() {
        return "LinkCandidate[legs=" + legs + ", seller=" + seller + ", precision=" + precision + "]";
    }
}
