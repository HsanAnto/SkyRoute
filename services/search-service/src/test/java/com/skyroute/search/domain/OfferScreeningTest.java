package com.skyroute.search.domain;

import static com.skyroute.search.domain.TestData.RATES;
import static com.skyroute.search.domain.TestData.SEGMENT;
import static com.skyroute.search.domain.TestData.SLICE;
import static com.skyroute.search.domain.TestData.rawOffer;
import static com.skyroute.search.domain.TestData.rawOfferWithToken;
import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.search.domain.RawOffer.RawSegment;
import com.skyroute.search.domain.RawOffer.RawSlice;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** BR3.3: one bad offer is left out with a reason and does not discard the good ones. */
class OfferScreeningTest {

    private static final RawOffer GOOD = rawOffer("ign-001", "1000.00", "USD");

    @Test
    void keepsAGoodOfferWithEverythingTheProviderSent() {
        OfferScreening.Result result = OfferScreening.screen(Provider.IGNAV, List.of(GOOD), RATES);

        assertThat(result.leftOut()).isEmpty();
        ProviderOffer offer = result.usable().getFirst();
        assertThat(offer.providerOfferId()).isEqualTo("ign-001");
        assertThat(offer.price()).isEqualTo(Money.of("1000.00", "USD"));
        assertThat(offer.bookingType()).isEqualTo(BookingType.REDIRECT);
        assertThat(offer.bookingLink().value()).isEqualTo("https://www.example.com/book/1");
        Slice slice = offer.slices().getFirst();
        assertThat(slice.stops()).isZero();
        assertThat(slice.segments().getFirst().departure()).isEqualTo(LocalDateTime.of(2027, 1, 21, 15, 35));
    }

    @ParameterizedTest
    @MethodSource("brokenOffers")
    void leavesOutABrokenOfferWithItsReasonAndKeepsTheGoodOne(RawOffer broken, LeftOutReason reason) {
        OfferScreening.Result result = OfferScreening.screen(Provider.IGNAV, Arrays.asList(broken, GOOD), RATES);

        assertThat(result.usable()).extracting(ProviderOffer::providerOfferId).containsExactly("ign-001");
        assertThat(result.leftOut()).containsExactly(Map.entry(reason, 1));
    }

    static Stream<Arguments> brokenOffers() {
        return Stream.of(
                Arguments.of(rawOffer(null, "10", "USD"), LeftOutReason.OFFER_ID),
                Arguments.of(rawOffer(" ", "10", "USD"), LeftOutReason.OFFER_ID),
                Arguments.of(rawOffer("a\nb", "10", "USD"), LeftOutReason.OFFER_ID),
                Arguments.of(rawOffer("vuelo-ñ", "10", "USD"), LeftOutReason.OFFER_ID),
                Arguments.of(rawOffer("x".repeat(257), "10", "USD"), LeftOutReason.OFFER_ID),
                Arguments.of(rawOffer("x", null, "USD"), LeftOutReason.PRICE),
                Arguments.of(rawOffer("x", "0.00", "USD"), LeftOutReason.PRICE),
                Arguments.of(rawOffer("x", "-5", "USD"), LeftOutReason.PRICE),
                Arguments.of(rawOffer("x", "ten", "USD"), LeftOutReason.PRICE),
                Arguments.of(rawOffer("x", "10", "GBP"), LeftOutReason.CURRENCY),
                Arguments.of(rawOffer("x", "10", null), LeftOutReason.CURRENCY),
                Arguments.of(withType(null), LeftOutReason.BOOKING_TYPE),
                Arguments.of(withType("PHONE"), LeftOutReason.BOOKING_TYPE),
                Arguments.of(withSlices(null), LeftOutReason.SLICES),
                Arguments.of(withSlices(List.of()), LeftOutReason.SLICES),
                Arguments.of(withSlices(List.of(SLICE, SLICE, SLICE)), LeftOutReason.SLICES),
                Arguments.of(withSlices(Collections.singletonList(null)), LeftOutReason.SLICES),
                Arguments.of(
                        withSlices(List.of(new RawSlice("BOG", "MAD", 0, List.of(SEGMENT)))), LeftOutReason.SLICES),
                Arguments.of(
                        withSlices(List.of(new RawSlice("BOG", "MAD", null, List.of(SEGMENT)))), LeftOutReason.SLICES),
                Arguments.of(withSlices(List.of(new RawSlice("BOG", null, 5, List.of(SEGMENT)))), LeftOutReason.SLICES),
                Arguments.of(withSlices(List.of(new RawSlice("BOG", "MAD", 5, List.of()))), LeftOutReason.SEGMENTS),
                Arguments.of(withSegment("IB6586", "tomorrow"), LeftOutReason.SEGMENTS),
                Arguments.of(withSegment("IB6586", "2027-01-21T15:35:00Z"), LeftOutReason.SEGMENTS),
                Arguments.of(withSegment(" ", "2027-01-21T15:35"), LeftOutReason.SEGMENTS),
                Arguments.of(null, LeftOutReason.UNREADABLE));
    }

    @Test
    void keepsTheFirstOfTwoOffersWithTheSameId() {
        OfferScreening.Result result =
                OfferScreening.screen(Provider.IGNAV, List.of(GOOD, rawOffer("ign-001", "5.00", "USD")), RATES);

        assertThat(result.usable())
                .singleElement()
                .satisfies(offer -> assertThat(offer.price()).isEqualTo(Money.of("1000.00", "USD")));
        assertThat(result.leftOut()).containsEntry(LeftOutReason.REPEATED_ID, 1);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
            strings = {
                "http://www.example.com/book",
                "javascript:alert(1)",
                "/book/1",
                "https:///book",
                "https://user:secret@www.example.com/book",
                "https://www.example.com/a b",
                "not a link"
            })
    void removesAnUnsafeBookingLinkAndKeepsTheOffer(String link) {
        RawOffer raw = new RawOffer("x", "10", "USD", "REDIRECT", link, null, List.of(SLICE));

        OfferScreening.Result result = OfferScreening.screen(Provider.IGNAV, List.of(raw), RATES);

        assertThat(result.usable())
                .singleElement()
                .satisfies(offer -> assertThat(offer.bookingLink()).isNull());
        assertThat(result.leftOut()).isEmpty();
    }

    @Test
    void keepsTheTokenAndDropsOneThatBreaksTheContractWithoutLosingTheOffer() {
        RawOffer good = rawOfferWithToken("good", "10", "marker-token");
        RawOffer broken = rawOfferWithToken("broken", "10", "t".repeat(2049));

        OfferScreening.Result result = OfferScreening.screen(Provider.IGNAV, List.of(good, broken), RATES);

        assertThat(result.usable()).hasSize(2);
        assertThat(result.usable().getFirst().bookingToken().value()).isEqualTo("marker-token");
        assertThat(result.usable().getLast().bookingToken()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"a/b", "../b", "a.b", "a b", "a?b"})
    void leavesOutAnOfferOfSkyRouteAirWhoseIdCannotBePartOfAnAddress(String id) {
        List<RawOffer> offers = List.of(rawOffer(id, "10", "USD"), rawOffer("FL-7_a", "10", "USD"));

        OfferScreening.Result result = OfferScreening.screen(Provider.SKYROUTE_AIR, offers, RATES);

        assertThat(result.usable()).extracting(ProviderOffer::providerOfferId).containsExactly("FL-7_a");
        assertThat(result.leftOut()).containsExactly(Map.entry(LeftOutReason.OFFER_ID, 1));
        assertThat(OfferScreening.screen(Provider.SERPAPI, offers, RATES).usable())
                .hasSize(2);
    }

    @Test
    void keepsThe200CheapestUsableOffersComparedInOneCurrency() {
        List<RawOffer> offers = new ArrayList<>();
        offers.add(rawOffer("broken", "ten", "USD"));
        // 360 EUR are 400 USD: dearer than every other offer although its number is lower.
        offers.add(rawOffer("euros", "360", "EUR"));
        // 400,000 COP are 100 USD: the cheapest although its number is the highest.
        offers.add(rawOffer("pesos", "400000", "COP"));
        IntStream.range(0, 200).forEach(i -> offers.add(rawOffer("o" + i, Integer.toString(399 - i), "USD")));

        OfferScreening.Result result = OfferScreening.screen(Provider.IGNAV, offers, RATES);

        assertThat(result.usable())
                .hasSize(200)
                .extracting(ProviderOffer::providerOfferId)
                .contains("pesos", "o1", "o199")
                .doesNotContain("euros", "o0", "broken");
        assertThat(result.leftOut())
                .containsOnly(Map.entry(LeftOutReason.OVER_LIMIT, 2), Map.entry(LeftOutReason.PRICE, 1));
    }

    @Test
    void whichOf201OffersWithTheSamePriceStaysDoesNotDependOnTheirOrder() {
        List<RawOffer> offers = IntStream.range(100, 301)
                .mapToObj(i -> rawOffer("o" + i, "10", "USD"))
                .toList();

        assertThat(idsOf(offers)).hasSize(200).doesNotContain("o300");
        assertThat(idsOf(offers.reversed())).containsExactlyInAnyOrderElementsOf(idsOf(offers));
    }

    @Test
    void keepsTheOrderInWhichTheOffersCame() {
        assertThat(idsOf(List.of(rawOffer("b", "20", "USD"), rawOffer("c", "10", "USD"), rawOffer("a", "15", "USD"))))
                .containsExactly("b", "c", "a");
    }

    private static List<String> idsOf(List<RawOffer> offers) {
        return OfferScreening.screen(Provider.IGNAV, offers, RATES).usable().stream()
                .map(ProviderOffer::providerOfferId)
                .toList();
    }

    private static RawOffer withType(String bookingType) {
        return new RawOffer("x", "10", "USD", bookingType, null, null, List.of(SLICE));
    }

    private static RawOffer withSlices(List<RawSlice> slices) {
        return new RawOffer("x", "10", "USD", "REDIRECT", null, null, slices);
    }

    private static RawOffer withSegment(String flightNumber, String departure) {
        RawSegment segment =
                new RawSegment("IB", null, flightNumber, "BOG", "MAD", departure, "2027-01-22T08:20", null);
        return withSlices(List.of(new RawSlice("BOG", "MAD", 645, List.of(segment))));
    }
}
