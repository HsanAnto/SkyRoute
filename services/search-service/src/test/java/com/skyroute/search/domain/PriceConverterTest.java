package com.skyroute.search.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** BR6.1 to BR6.3 with 1 USD = 0.90 EUR = 4000 COP. */
class PriceConverterTest {

    private final PriceConverter converter = new PriceConverter(TestData.RATES);

    @ParameterizedTest
    @CsvSource({
        "1000.00, USD, EUR, 900.00",
        "1000.00, USD, COP, 4000000",
        "900.00,  EUR, USD, 1000.00",
        "4000000, COP, EUR, 900.00",
        // 100 / 0.90 = 111.111...
        "100.00,  EUR, USD, 111.11",
        // 1 EUR = 4000 / 0.90 = 4444.44 COP, which has no decimals
        "1.00,    EUR, COP, 4444"
    })
    void convertsWithTheRatesAndMarksThePriceApproximate(String amount, String from, Currency to, String expected) {
        PriceConverter.ShownPrice shown = converter.convert(Money.of(amount, from), to);

        assertThat(shown.price().amountAsString()).isEqualTo(expected);
        assertThat(shown.price().currency()).isEqualTo(to.name());
        assertThat(shown.approximate()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"1000, USD, 1000.00", "1000.5, EUR, 1000.50", "4000000.00, COP, 4000000"})
    void keepsAPriceAlreadyInTheRequestedCurrencyAndDoesNotMarkIt(String amount, Currency currency, String expected) {
        PriceConverter.ShownPrice shown = converter.convert(Money.of(amount, currency.name()), currency);

        assertThat(shown.price().amountAsString()).isEqualTo(expected);
        assertThat(shown.approximate()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
        // Exactly half goes to the even neighbor, down and up.
        "0.125, USD, USD, 0.12",
        "0.135, USD, USD, 0.14",
        "10000, COP, USD, 2.50",
        // 0.05 USD = 0.045 EUR and 0.15 USD = 0.135 EUR
        "0.05,  USD, EUR, 0.04",
        "0.15,  USD, EUR, 0.14"
    })
    void roundsHalfEvenOnceAtTheEnd(String amount, String from, Currency to, String expected) {
        assertThat(converter.convert(Money.of(amount, from), to).price().amountAsString())
                .isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "1,000.00", "1e3", "NaN", "1000.", "+5"})
    void refusesAnAmountThatIsNotAPlainDecimal(String amount) {
        assertThatIllegalArgumentException().isThrownBy(() -> Money.of(amount, "USD"));
    }

    @Test
    void ratesMustCoverEveryCurrencyAndBeGreaterThanZero() {
        assertThat(TestData.RATES.supports("EUR")).isTrue();
        assertThat(TestData.RATES.supports("GBP")).isFalse();
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ExchangeRates("v", Map.of(Currency.USD, BigDecimal.ONE)))
                .withMessageContaining("EUR");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ExchangeRates(
                        "v",
                        Map.of(
                                Currency.USD,
                                BigDecimal.ONE,
                                Currency.EUR,
                                BigDecimal.ZERO,
                                Currency.COP,
                                BigDecimal.TEN)))
                .withMessageContaining("EUR");
    }
}
