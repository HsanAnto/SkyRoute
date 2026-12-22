package com.skyroute.search.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Shows a provider's price in the requested currency (BR6.1 to BR6.3). The multiplication is exact and there is one
 * rounding, half-even, at the end.
 */
public class PriceConverter {

    private final ExchangeRates rates;

    public PriceConverter(ExchangeRates rates) {
        this.rates = rates;
    }

    /**
     * @param price the price in the requested currency
     * @param approximate true only when it was converted
     */
    public record ShownPrice(Money price, boolean approximate) {}

    /** @throws IllegalArgumentException if the price is in a currency without a rate */
    public ShownPrice convert(Money price, Currency requested) {
        Currency own = Currency.of(price.currency())
                .orElseThrow(() -> new IllegalArgumentException("no rate for the currency of the price"));
        if (own == requested) {
            BigDecimal amount = price.amount().setScale(requested.decimals(), RoundingMode.HALF_EVEN);
            return new ShownPrice(new Money(amount, requested.name()), false);
        }
        BigDecimal amount = price.amount()
                .multiply(rates.rateOf(requested))
                .divide(rates.rateOf(own), requested.decimals(), RoundingMode.HALF_EVEN);
        return new ShownPrice(new Money(amount, requested.name()), true);
    }
}
