package com.skyroute.search.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** BR3.3 and entities.md (StubSearchResult, StubOffer, Money, ProviderStatus). Written before the domain classes. */
class StubSearchResultTest {

    private static final Segment IB_6586 =
            new Segment("IB", "Iberia", "IB6586", "BOG", "MAD", "2027-01-20T15:35", "2027-01-21T08:20", "A350");
    private static final Segment AV_26 =
            new Segment("AV", "Avianca", "AV26", "BOG", "MAD", "2027-01-20T19:05", "2027-01-21T11:55", "B787");

    private static StubOffer offer(String providerOfferId, String amount, Segment segment) {
        Slice slice = new Slice("BOG", "MAD", 645, 0, List.of(segment));
        return StubOffer.fromProvider(
                providerOfferId, Money.of(amount, "USD"), "https://www.example.com/ignav/" + providerOfferId, slice);
    }

    @Test
    void twoProviderOffersGiveACompleteResultWithOneIgnavOkStatus() {
        List<StubOffer> offers =
                List.of(offer("stub_ign-001", "1000.00", IB_6586), offer("stub_ign-002", "1150.50", AV_26));

        StubSearchResult result = StubSearchResult.complete("search-1", offers, 120);

        assertThat(result.searchId()).isEqualTo("search-1");
        assertThat(result.status()).isEqualTo(SearchStatus.COMPLETE);
        assertThat(result.offers()).hasSize(2);
        assertThat(result.providers()).singleElement().satisfies(status -> {
            assertThat(status.provider()).isEqualTo(ProviderStatus.IGNAV);
            assertThat(status.status()).isEqualTo(ProviderStatus.State.OK);
            assertThat(status.offers()).isEqualTo(2);
            assertThat(status.latencyMs()).isEqualTo(120L);
        });
    }

    @Test
    void moneyKeepsTheAmountAsBigDecimalWithItsCurrency() {
        Money price = Money.of("1000.00", "USD");

        assertThat(price.amount()).isInstanceOf(BigDecimal.class).isEqualByComparingTo(new BigDecimal("1000.00"));
        assertThat(price.currency()).isEqualTo("USD");
        assertThat(price.amountAsString()).isEqualTo("1000.00");
        assertThat(Money.of("999.5", "USD").amountAsString()).isEqualTo("999.50");
        assertThat(Money.of("0.10", "EUR").amount()).isEqualByComparingTo("0.1");
    }

    @Test
    void moneyRejectsMoreThanTwoDecimalsANonNumberAndABadCurrency() {
        assertThatThrownBy(() -> Money.of("10.001", "USD")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Money.of("ten", "USD")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Money.of("10.00", "usd")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Money.of(null, "USD")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void offerIdsKeepTheStubPrefix() {
        StubOffer stub = offer("stub_ign-001", "1000.00", IB_6586);

        assertThat(stub.offerId()).isEqualTo("stub_ign-001").startsWith("stub_");
        assertThat(stub.provider()).isEqualTo(ProviderStatus.IGNAV);
        assertThat(stub.bookingType()).isEqualTo("REDIRECT");
        assertThat(stub.slices()).hasSize(1);
        assertThatThrownBy(() -> offer("ign-001", "1000.00", IB_6586))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("stub_");
    }

    @Test
    void itineraryKeyFingerprintsCarrierFlightNumberAndDepartureOfEverySegment() {
        StubOffer stub = offer("stub_ign-001", "1000.00", IB_6586);

        assertThat(stub.itineraryKey()).isEqualTo("IB6586@2027-01-20T15:35");
    }

    @Test
    void resultIsImmutableAndRejectsANegativeLatency() {
        List<StubOffer> offers = new ArrayList<>(List.of(offer("stub_ign-001", "1000.00", IB_6586)));
        StubSearchResult result = StubSearchResult.complete("search-2", offers, 0);
        offers.clear();

        assertThat(result.offers()).hasSize(1);
        assertThatThrownBy(() -> result.offers().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> StubSearchResult.complete("search-3", List.of(), -1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aSliceNeedsAtLeastOneSegment() {
        assertThatThrownBy(() -> new Slice("BOG", "MAD", 645, 0, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
