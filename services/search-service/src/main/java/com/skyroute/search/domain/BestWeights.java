package com.skyroute.search.domain;

/** How much price, duration and stops count for the best offer, in percent (BR5.3). */
public record BestWeights(int price, int duration, int stops) {

    private static final int TOTAL = 100;

    public BestWeights {
        if (price < 0 || duration < 0 || stops < 0 || price + duration + stops != TOTAL) {
            throw new IllegalArgumentException("the weights must be 0 or more and add up to 100");
        }
    }
}
