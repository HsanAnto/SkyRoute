package com.skyroute.search.domain;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Fixed exchange rates (C7).
 *
 * @param version date the rates were set
 * @param rates units per 1 USD, one for every {@link Currency}, each greater than 0
 */
public record ExchangeRates(String version, Map<Currency, BigDecimal> rates) {

    public ExchangeRates {
        if (version == null || version.isBlank()) {
            throw new IllegalArgumentException("version is required");
        }
        for (Currency currency : Currency.values()) {
            BigDecimal rate = rates.get(currency);
            if (rate == null || rate.signum() <= 0) {
                throw new IllegalArgumentException("the rate of " + currency + " must be greater than 0");
            }
        }
        if (rates.get(Currency.USD).compareTo(BigDecimal.ONE) != 0) {
            throw new IllegalArgumentException("the rate of USD must be 1, because rates are per 1 USD");
        }
        rates = Map.copyOf(rates);
    }

    public boolean supports(String currencyCode) {
        return Currency.of(currencyCode).isPresent();
    }

    BigDecimal rateOf(Currency currency) {
        return rates.get(currency);
    }
}
