package com.skyroute.search.domain;

import java.util.Arrays;
import java.util.Optional;

/** The cabins a traveler can ask for (BR2.6). */
public enum Cabin {
    ECONOMY,
    PREMIUM_ECONOMY,
    BUSINESS,
    FIRST;

    public static Optional<Cabin> of(String code) {
        return Arrays.stream(values())
                .filter(cabin -> cabin.name().equals(code))
                .findFirst();
    }
}
