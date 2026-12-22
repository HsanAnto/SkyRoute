package com.skyroute.search.domain;

import java.util.EnumMap;
import java.util.Map;

/**
 * Passenger counts of a search (BR2.5): 1 to 9 in total, at least one adult, no more infants than adults.
 *
 * @param adults adults
 * @param children children
 * @param infants infants
 */
public record Passengers(int adults, int children, int infants) {

    public static final int MAX_TOTAL = 9;

    /** What a broken rule is about; each caller maps it to its own field name. */
    public enum Count {
        ADULTS,
        CHILDREN,
        INFANTS,
        TOTAL
    }

    public Passengers {
        Map<Count, String> broken = check(adults, children, infants);
        if (!broken.isEmpty()) {
            throw new IllegalArgumentException("invalid passenger counts: " + broken);
        }
    }

    public int total() {
        return adults + children + infants;
    }

    /** Every broken rule with its message; empty when the counts are valid. */
    public static Map<Count, String> check(int adults, int children, int infants) {
        Map<Count, String> broken = new EnumMap<>(Count.class);
        if (adults < 1) {
            broken.put(Count.ADULTS, "must be at least 1");
        }
        if (children < 0) {
            broken.put(Count.CHILDREN, "must be 0 or more");
        }
        if (infants < 0) {
            broken.put(Count.INFANTS, "must be 0 or more");
        } else if (infants > Math.max(adults, 0)) {
            broken.put(Count.INFANTS, "must not be more than the adults");
        }
        long total = (long) Math.max(adults, 0) + Math.max(children, 0) + Math.max(infants, 0);
        if (total > MAX_TOTAL) {
            broken.put(Count.TOTAL, "must be at most " + MAX_TOTAL + " in total");
        }
        return broken;
    }
}
