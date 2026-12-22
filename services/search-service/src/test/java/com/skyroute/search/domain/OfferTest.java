package com.skyroute.search.domain;

import static com.skyroute.search.domain.TestData.offer;
import static com.skyroute.search.domain.TestData.offerDeparting;
import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.search.domain.RawOffer.RawSegment;
import com.skyroute.search.domain.RawOffer.RawSlice;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Offers as the traveler sees them: identity, price and order (BR3.5, BR6.1, BR6.2). */
class OfferTest {

    private static final String FINGERPRINT = new SearchKey(Provider.IGNAV, TestData.REQUEST).fingerprint();
    private static final PriceConverter CONVERTER = new PriceConverter(TestData.RATES);

    @Test
    void carriesTheOfferIdOfItsSearchAndThePriceInTheRequestedCurrency() {
        Offer shown = show(offer("ign-001", "1000.00", "USD"), Currency.EUR);

        assertThat(shown.offerId()).isEqualTo(new OfferId(Provider.IGNAV, "ign-001", FINGERPRINT));
        assertThat(shown.price()).isEqualTo(Money.of("900.00", "EUR"));
        assertThat(shown.approximatePrice()).isTrue();
        assertThat(show(offer("ign-001", "1000.00", "USD"), Currency.USD).approximatePrice())
                .isFalse();
    }

    @Test
    void theItineraryKeyDependsOnlyOnCarrierFlightNumberAndDepartureOfEverySegment() {
        Offer base = show(offer("a", "10", "USD"), Currency.USD);

        assertThat(show(offer("b", "99", "EUR"), Currency.COP).itineraryKey()).isEqualTo(base.itineraryKey());
        assertThat(show(offerDeparting("a", "10", "2027-01-21T15:36"), Currency.USD)
                        .itineraryKey())
                .isNotEqualTo(base.itineraryKey());
        assertThat(show(twoSegments(), Currency.USD).itineraryKey()).isNotEqualTo(base.itineraryKey());
    }

    @Test
    void ordersByPriceThenDepartureThenOfferId() {
        List<ProviderOffer> offers = List.of(
                offerDeparting("d", "20", "2027-01-21T06:00"),
                offerDeparting("b", "10", "2027-01-21T09:00"),
                offerDeparting("a", "10", "2027-01-21T09:00"),
                offerDeparting("c", "10", "2027-01-21T08:00"));

        assertThat(sorted(offers)).containsExactly("c", "a", "b", "d");
        assertThat(sorted(offers.reversed())).containsExactly("c", "a", "b", "d");
    }

    @Test
    void ordersByThePriceAfterRounding() {
        // 1.001 and 1.002 USD both show as 1.00, so the departure decides.
        assertThat(sorted(List.of(
                        offerDeparting("late", "1.001", "2027-01-21T09:00"),
                        offerDeparting("early", "1.002", "2027-01-21T08:00"))))
                .containsExactly("early", "late");
    }

    @Test
    void stopsAreOneLessThanTheSegments() {
        assertThat(twoSegments().slices().getFirst().stops()).isEqualTo(1);
    }

    @Test
    void theLinkCanBeAskedForOnlyWithATokenNoLinkAndAStoredSearch() {
        ProviderOffer withToken = TestData.offerWithToken("a", "10", "marker-token");
        ProviderOffer withLinkToo = usable("REDIRECT", "https://www.example.com/book", "marker-token");
        ProviderOffer direct = usable("DIRECT", null, "marker-token");
        ProviderOffer withNeither = offerDeparting("a", "10", "2027-01-21T09:00");

        assertThat(show(withToken, Currency.USD).bookingLinkOnRequest()).isTrue();
        assertThat(Offer.show(withToken, Provider.IGNAV, FINGERPRINT, Currency.USD, CONVERTER, false)
                        .bookingLinkOnRequest())
                .isFalse();
        assertThat(show(withLinkToo, Currency.USD).bookingLinkOnRequest()).isFalse();
        assertThat(show(direct, Currency.USD).bookingLinkOnRequest()).isFalse();
        assertThat(show(withNeither, Currency.USD).bookingLinkOnRequest()).isFalse();
    }

    private static ProviderOffer usable(String bookingType, String link, String token) {
        RawOffer raw = new RawOffer("a", "10", "USD", bookingType, link, token, List.of(TestData.SLICE));
        return OfferScreening.screen(List.of(raw), TestData.RATES).usable().getFirst();
    }

    private static ProviderOffer twoSegments() {
        RawSegment second =
                new RawSegment("IB", null, "IB1", "MIA", "MAD", "2027-01-21T22:00", "2027-01-22T08:20", null);
        RawSlice slice = new RawSlice("BOG", "MAD", 900, List.of(TestData.SEGMENT, second));
        return OfferScreening.screen(
                        List.of(new RawOffer("a", "10", "USD", "REDIRECT", null, null, List.of(slice))), TestData.RATES)
                .usable()
                .getFirst();
    }

    private static Offer show(ProviderOffer offer, Currency currency) {
        return Offer.show(offer, Provider.IGNAV, FINGERPRINT, currency, CONVERTER, true);
    }

    private static Stream<String> stream(List<ProviderOffer> offers) {
        return offers.stream()
                .map(offer -> show(offer, Currency.USD))
                .sorted(Offer.SHOWN_ORDER)
                .map(offer -> offer.offerId().providerOfferId());
    }

    private static List<String> sorted(List<ProviderOffer> offers) {
        return stream(offers).toList();
    }
}
