package com.skyroute.search.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Amount and currency (team practice: {@code BigDecimal} in Java, decimal string in APIs; never floating point).
 *
 * @param amount the amount, at most 2 decimals
 * @param currency ISO 4217 code, three uppercase letters
 */
public record Money(BigDecimal amount, String currency) {

    private static final Pattern CURRENCY = Pattern.compile("^[A-Z]{3}$");
    private static final Pattern DECIMAL = Pattern.compile("^-?[0-9]{1,15}(\\.[0-9]{1,2})?$");

    public Money {
        if (amount == null) {
            throw new IllegalArgumentException("amount is required");
        }
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("amount has more than 2 decimals");
        }
        if (currency == null || !CURRENCY.matcher(currency).matches()) {
            throw new IllegalArgumentException("currency must be an ISO 4217 code");
        }
    }

    /**
     * Parses a decimal string such as {@code "1000.00"}.
     *
     * @throws IllegalArgumentException if the amount is not a decimal with at most 2 decimals or the currency is not
     *     an ISO 4217 code
     */
    public static Money of(String amount, String currency) {
        if (amount == null || !DECIMAL.matcher(amount).matches()) {
            throw new IllegalArgumentException("amount must be a decimal string with at most 2 decimals");
        }
        return new Money(new BigDecimal(amount), currency);
    }

    /** The amount as a decimal string with exactly 2 decimals, as the C1 contract carries it. */
    public String amountAsString() {
        return amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Money that && amount.compareTo(that.amount) == 0 && currency.equals(that.currency);
    }

    @Override
    public int hashCode() {
        return Objects.hash(amount.stripTrailingZeros(), currency);
    }
}
