package com.skyroute.ignav.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** BR2.3: prices are asked for the country of the traveler's currency. */
class MarketTest {

    @ParameterizedTest
    @CsvSource(
            value = {"USD, US", "EUR, ES", "COP, CO", "GBP, US", "usd, US", "'', US", "null, US"},
            nullValues = "null")
    void eachCurrencyHasItsCountryAndAnyOtherAsksForTheUnitedStates(String currency, Market market) {
        assertThat(Market.ofCurrency(currency)).isEqualTo(market);
    }
}
