package com.skyroute.ignav.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

/** An amount above zero with 2 decimals, and its currency. Never floating point. */
public record Money(BigDecimal amount, String currency) {

    static final int DECIMALS = 2;

    private static final int MAX_INTEGER_DIGITS = 12;
    private static final int MAX_DECIMALS_READ = 30;
    private static final Pattern CURRENCY_CODE = Pattern.compile("[A-Z]{3}");

    /** The price, or {@code null} when the two values are not one. */
    public static Money of(BigDecimal amount, String currency) {
        BigDecimal price = price(amount);
        return price != null && isCurrency(currency) ? new Money(price, currency) : null;
    }

    static boolean isCurrency(String text) {
        return text != null && CURRENCY_CODE.matcher(text).matches();
    }

    /**
     * The amount with 2 decimals, rounded half-even, or {@code null} when it is not a price. The size is checked before
     * rounding: {@code 1e999999999} is a short text, but writing it out would need a gigabyte.
     */
    static BigDecimal price(BigDecimal amount) {
        if (amount == null
                || amount.signum() <= 0
                || amount.scale() > MAX_DECIMALS_READ
                || (long) amount.precision() - amount.scale() > MAX_INTEGER_DIGITS) {
            return null;
        }
        BigDecimal rounded = amount.setScale(DECIMALS, RoundingMode.HALF_EVEN);
        return rounded.signum() > 0 ? rounded : null;
    }

    public String amountAsString() {
        return amount.toPlainString();
    }
}
