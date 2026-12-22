package com.skyroute.search.domain;

import java.util.Arrays;
import java.util.Optional;

/** Where an offer is booked: on the provider's site or in SkyRoute (C1). */
public enum BookingType {
    REDIRECT,
    DIRECT;

    public static Optional<BookingType> of(String name) {
        return Arrays.stream(values()).filter(type -> type.name().equals(name)).findFirst();
    }
}
