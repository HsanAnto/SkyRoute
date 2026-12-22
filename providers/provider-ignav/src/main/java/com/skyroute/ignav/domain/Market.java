package com.skyroute.ignav.domain;

/** The country whose prices are asked for, chosen by the traveler's currency (BR2.3). */
public enum Market {
    US,
    ES,
    CO;

    /** Ignav has prices for a country and not for a currency; without a known currency it is the United States. */
    public static Market ofCurrency(String currency) {
        return switch (currency) {
            case "EUR" -> ES;
            case "COP" -> CO;
            case null, default -> US;
        };
    }
}
