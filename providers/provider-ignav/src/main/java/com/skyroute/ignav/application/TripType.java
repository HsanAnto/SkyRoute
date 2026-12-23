package com.skyroute.ignav.application;

/** Ignav needs about twice as long for a round trip, so its times are measured apart. The names are metric labels. */
public enum TripType {
    ONE_WAY,
    ROUND_TRIP;

    /** @param slices directions of the trip, 1 or 2 */
    static TripType ofSlices(int slices) {
        return slices == 1 ? ONE_WAY : ROUND_TRIP;
    }
}
