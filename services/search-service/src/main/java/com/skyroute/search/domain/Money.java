package com.skyroute.search.domain;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Amount and currency (team practice: {@code BigDecimal} in Java, decimal string in APIs; never floating point).
 *
 * @param amount the amount; a provider may send more decimals than its currency uses, {@link PriceConverter} rounds
 * @param currency ISO 4217 code, three uppercase letters
 */
public record Money(BigDecimal amount, String currency) {

    private static final Pattern CURRENCY_CODE = Pattern.compile("^[A-Z]{3}$");
    private static final Pattern DECIMAL = Pattern.compile("^-?[0-9]{1,15}(\\.[0-9]{1,6})?$");

    public Money {
        if (amount == null) {
            throw new IllegalArgumentException("amount is required");
        }
        if (currency == null || !CURRENCY_CODE.matcher(currency).matches()) {
            throw new IllegalArgumentException("currency must be an ISO 4217 code");
        }
    }

    /**
     * Parses a decimal string such as {@code "1000.00"}.
     *
     * @throws IllegalArgumentException if the amount is not a plain decimal or the currency is not an ISO 4217 code
     */
    public static Money of(String amount, String currency) {
        if (amount == null || !DECIMAL.matcher(amount).matches()) {
            throw new IllegalArgumentException("amount must be a decimal string");
        }
        return new Money(new BigDecimal(amount), currency);
    }

    /** The amount as a decimal string, with the decimals it has. */
    public String amountAsString() {
        return amount.toPlainString();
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
