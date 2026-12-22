package com.skyroute.search.domain;

import java.util.Arrays;
import java.util.Optional;

/** The currencies prices are shown in, with the decimals each one uses (BR2.6, BR6.3). */
public enum Currency {
    USD(2),
    EUR(2),
    COP(0);

    private final int decimals;

    Currency(int decimals) {
        this.decimals = decimals;
    }

    public int decimals() {
        return decimals;
    }

    public static Optional<Currency> of(String code) {
        return Arrays.stream(values())
                .filter(currency -> currency.name().equals(code))
                .findFirst();
    }
}
