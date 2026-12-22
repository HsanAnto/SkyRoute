package com.skyroute.ignav.domain;

import static com.skyroute.ignav.domain.TestItineraries.offer;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** BR3.4 and BR3.8: one offer for each ID, and at most 200. */
class OfferSelectionTest {

    @Test
    void ofTwoOffersWithTheSameFlightsTheCheaperIsKept() {
        OfferSelection selection =
                OfferSelection.of(List.of(offer(1, "20", "USD"), offer(2, "15", "USD"), offer(1, "10", "USD")));

        assertThat(selection.offers())
                .extracting(offer -> offer.price().amountAsString())
                .containsExactly("15.00", "10.00");
        assertThat(selection.repeated()).isEqualTo(1);
        assertThat(selection.overLimit()).isZero();
    }

    @Test
    void atEqualPriceOrInAnotherCurrencyTheFirstIsKept() {
        ProviderOffer first = offer(1, "20", "USD");

        assertThat(OfferSelection.of(List.of(first, offer(1, "20.00", "USD"), offer(1, "1", "EUR")))
                        .offers())
                .containsExactly(first);
    }

    @ParameterizedTest
    @CsvSource({"199, 199, 0", "200, 200, 0", "201, 200, 1"})
    void atMostTwoHundredOffersAreKept(int received, int kept, int overLimit) {
        OfferSelection selection = OfferSelection.of(descending(received, "USD"));

        assertThat(selection.offers()).hasSize(kept);
        assertThat(selection.overLimit()).isEqualTo(overLimit);
    }

    @Test
    void theCheapestAreKeptInTheOrderOfIgnav() {
        List<ProviderOffer> received = descending(203, "USD");

        assertThat(OfferSelection.of(received).offers()).isEqualTo(received.subList(3, 203));
    }

    @Test
    void atEqualPriceTheFirstOnesAreKept() {
        List<ProviderOffer> received = new ArrayList<>();
        for (int i = 1; i <= 202; i++) {
            received.add(offer(i, "10", "USD"));
        }

        assertThat(OfferSelection.of(received).offers()).isEqualTo(received.subList(0, 200));
    }

    @Test
    void withTwoCurrenciesTheFirstTwoHundredAreKept() {
        List<ProviderOffer> received = new ArrayList<>(descending(201, "USD"));
        received.add(offer(9_999, "1", "EUR"));

        OfferSelection selection = OfferSelection.of(received);

        assertThat(selection.offers()).isEqualTo(received.subList(0, 200));
        assertThat(selection.overLimit()).isEqualTo(2);
    }

    /** Different flights, each one cheaper than the one before. */
    private static List<ProviderOffer> descending(int count, String currency) {
        List<ProviderOffer> offers = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            offers.add(offer(i, String.valueOf(1_000 - i), currency));
        }
        return offers;
    }
}
