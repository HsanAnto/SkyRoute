package com.skyroute.search.domain;

import static com.skyroute.search.domain.Provider.IGNAV;
import static com.skyroute.search.domain.Provider.SERPAPI;
import static com.skyroute.search.domain.Provider.SKYROUTE_AIR;
import static com.skyroute.search.domain.ShownOffers.ids;
import static com.skyroute.search.domain.ShownOffers.shown;
import static com.skyroute.search.domain.ShownOffers.slice;
import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.search.domain.RawOffer.RawSegment;
import com.skyroute.search.domain.RawOffer.RawSlice;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** BR4.1 to BR4.3: one card for the same flights, at the cheapest site, with the other sites beside it. */
class OfferGroupingTest {

    private static final String OUT = "IB6586@2027-01-21T15:35";
    private static final String BACK = "IB6585@2027-01-28T12:00";

    @Test
    void theSameFlightsAtTwoSitesAreOneCardAtTheCheapestSite() {
        Offer ignav = shown(IGNAV, "ign", "1000.00", slice(645, OUT));
        Offer serpApi = shown(SERPAPI, "serp", "980.00", slice(645, OUT));

        OfferGrouping grouping = OfferGrouping.of(List.of(ignav, serpApi));

        assertThat(ids(grouping.cards())).containsExactly("serp");
        assertThat(grouping.cards().getFirst().alsoAvailableAt())
                .containsExactly(new OtherSite(
                        IGNAV,
                        ignav.offerId(),
                        Money.of("1000.00", "USD"),
                        false,
                        BookingLink.of("https://www.example.com/ign").orElseThrow(),
                        false));
        assertThat(grouping.repeated()).isEmpty();
        assertThat(grouping.notGrouped()).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("otherFlights")
    void anythingElseInTheFlightsMakesAnotherCard(List<RawSlice> other) {
        OfferGrouping grouping = OfferGrouping.of(List.of(
                shown(IGNAV, "base", "10", slice(645, OUT), slice(660, BACK)),
                shown(SERPAPI, "other", "10", other.toArray(RawSlice[]::new))));

        assertThat(ids(grouping.cards())).containsExactlyInAnyOrder("base", "other");
        assertThat(grouping.cards())
                .allSatisfy(card -> assertThat(card.alsoAvailableAt()).isEmpty());
    }

    static Stream<List<RawSlice>> otherFlights() {
        return Stream.of(
                List.of(slice(645, "IB6586@2027-01-22T15:35"), slice(660, BACK)), // another date
                List.of(slice(645, "IB6586@2027-01-21T15:36"), slice(660, BACK)), // another minute
                List.of(slice(645, OUT), slice(660, "IB6585@2027-01-29T12:00")), // another return
                List.of(slice(645, "BA6586@2027-01-21T15:35"), slice(660, BACK)), // the partner's number
                List.of(slice(645, "IB6587@2027-01-21T15:35"), slice(660, BACK)),
                List.of(slice(645, OUT)), // no return
                List.of(slice(645, BACK), slice(660, OUT))); // the same flights in another order
    }

    @Test
    void theFlightsDecideAndNotNamesDurationOrSeconds() {
        RawSegment named = new RawSegment(
                "IB", "Iberia", "IB6586", "BOG", "MAD", "2027-01-21T15:35:20", "2027-01-22T08:25", "A350");

        OfferGrouping grouping = OfferGrouping.of(List.of(
                shown(IGNAV, "a", "10", slice(645, OUT)),
                shown(SERPAPI, "b", "11", new RawSlice("BOG", "MAD", 650, List.of(named)))));

        assertThat(grouping.cards()).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"IB0026, IB26", "IB026, IB26", "IB000, IB0"})
    void zerosAtTheStartOfTheNumberAreIgnored(String one, String other) {
        OfferGrouping grouping = OfferGrouping.of(List.of(
                shown(IGNAV, "a", "10", slice(645, one + "@2027-01-21T15:35")),
                shown(SERPAPI, "b", "11", slice(645, other + "@2027-01-21T15:35"))));

        assertThat(grouping.cards()).hasSize(1);
        assertThat(grouping.cards().getFirst().itineraryKey())
                .isEqualTo(shown(SERPAPI, "b", "11", slice(645, other + "@2027-01-21T15:35"))
                        .itineraryKey());
    }

    @ParameterizedTest
    @CsvSource({
        "ib, ib6586",
        "IBE, IBE6586",
        "I, I6586",
        "12, 126586",
        "IB, 6586",
        "IB, IB 6586",
        "IB, IB",
        "IB, BA6586",
        "IB, IB6586A"
    })
    void anUnusualCarrierOrNumberIsACardOfItsOwnAndIsNamed(String carrier, String flightNumber) {
        RawSegment unusual =
                new RawSegment(carrier, null, flightNumber, "BOG", "MAD", "2027-01-21T15:35", "2027-01-22T08:20", null);
        RawSlice slice = new RawSlice("BOG", "MAD", 645, List.of(unusual));

        OfferGrouping grouping =
                OfferGrouping.of(List.of(shown(IGNAV, "a", "10", slice), shown(SERPAPI, "b", "11", slice)));

        assertThat(ids(grouping.cards())).containsExactlyInAnyOrder("a", "b");
        assertThat(grouping.cards())
                .allSatisfy(card -> assertThat(card.alsoAvailableAt()).isEmpty());
        assertThat(ids(grouping.notGrouped())).containsExactly("a", "b");
    }

    @Test
    void oneUnusualFlightOfAConnectionIsEnoughToKeepTheOfferApart() {
        RawSegment unusual =
                new RawSegment("IBE", null, "IBE1", "MAD", "BCN", "2027-01-22T10:00", "2027-01-22T11:00", null);
        RawSlice connection = new RawSlice("BOG", "BCN", 900, List.of(ShownOffers.segment(OUT), unusual));

        assertThat(OfferGrouping.of(List.of(shown(IGNAV, "a", "10", connection), shown(SERPAPI, "b", "10", connection)))
                        .cards())
                .hasSize(2);
    }

    @Test
    void atTheSamePriceAnExactOneGoesBeforeAConvertedOne() {
        // 9.00 EUR are 10.00 USD.
        Offer converted = shown(IGNAV, "ign", "9.00", "EUR", slice(645, OUT));
        Offer exact = shown(SERPAPI, "serp", "10.00", slice(645, OUT));

        assertThat(ids(OfferGrouping.of(List.of(converted, exact)).cards())).containsExactly("serp");
    }

    @Test
    void pricesAreComparedAfterRoundingAndThenTheOfferIdDecides() {
        // Both show as 10.00.
        Offer ignav = shown(IGNAV, "ign", "10.002", slice(645, OUT));
        Offer serpApi = shown(SERPAPI, "serp", "10.001", slice(645, OUT));
        String first = ignav.offerId().text().compareTo(serpApi.offerId().text()) < 0 ? "ign" : "serp";

        assertThat(ids(OfferGrouping.of(List.of(ignav, serpApi)).cards())).containsExactly(first);
        assertThat(ids(OfferGrouping.of(List.of(serpApi, ignav)).cards())).containsExactly(first);
    }

    @Test
    void everyOtherSiteIsListedOnceByPriceAndThenInTheFixedOrder() {
        Offer ignav = shown(IGNAV, "ign", "12", slice(645, OUT));
        Offer serpApi = shown(SERPAPI, "serp", "12", slice(645, OUT));
        Offer air = shown(SKYROUTE_AIR, "air", "10", slice(645, OUT));
        Offer cheaperSerpApi = shown(SERPAPI, "serp-cheap", "11", slice(645, OUT));

        assertThat(sites(List.of(ignav, serpApi, air))).containsExactly(IGNAV, SERPAPI);
        assertThat(sites(List.of(ignav, cheaperSerpApi, air))).containsExactly(SERPAPI, IGNAV);
    }

    @Test
    void ofTheSameSiteTwiceTheCheaperOfferIsUsedAndTheOtherCounted() {
        OfferGrouping grouping = OfferGrouping.of(List.of(
                shown(IGNAV, "ign-dear", "14", slice(645, OUT)),
                shown(IGNAV, "ign", "12", slice(645, OUT)),
                shown(SERPAPI, "serp-dearest", "19", slice(645, OUT)),
                shown(SERPAPI, "serp-dear", "15", slice(645, OUT)),
                shown(SERPAPI, "serp", "13", slice(645, OUT))));

        assertThat(ids(grouping.cards())).containsExactly("ign");
        assertThat(grouping.cards().getFirst().alsoAvailableAt())
                .singleElement()
                .satisfies(
                        other -> assertThat(other.offerId().providerOfferId()).isEqualTo("serp"));
        assertThat(grouping.repeated()).containsOnly(Map.entry(IGNAV, 1), Map.entry(SERPAPI, 2));
    }

    @Test
    void theOtherSiteSaysThatItsLinkCanBeAskedFor() {
        ProviderOffer withToken = TestData.offerWithToken("ign", "12", "marker-token");
        Offer ignav = Offer.show(
                withToken,
                IGNAV,
                new SearchKey(IGNAV, TestData.REQUEST).fingerprint(),
                Currency.USD,
                new PriceConverter(TestData.RATES),
                true);

        OfferGrouping grouping = OfferGrouping.of(List.of(ignav, shown(SERPAPI, "serp", "10", slice(645, OUT))));

        assertThat(grouping.cards().getFirst().alsoAvailableAt())
                .singleElement()
                .satisfies(other -> {
                    assertThat(other.bookingLink()).isNull();
                    assertThat(other.bookingLinkOnRequest()).isTrue();
                });
    }

    @Test
    void countsTheOffersOfEachSiteOnCardsAndAsOtherSites() {
        OfferGrouping grouping = OfferGrouping.of(List.of(
                shown(IGNAV, "ign-1", "12", slice(645, OUT)),
                shown(IGNAV, "ign-2", "12", slice(645, BACK)),
                shown(SERPAPI, "serp", "10", slice(645, OUT)),
                shown(SERPAPI, "serp-again", "11", slice(645, OUT))));

        assertThat(grouping.shownOffers(IGNAV)).isEqualTo(2);
        assertThat(grouping.shownOffers(SERPAPI)).isEqualTo(1);
        assertThat(grouping.shownOffers(SKYROUTE_AIR)).isZero();
    }

    @Test
    void theAnswerIsTheSameInWhateverOrderTheSitesEnded() {
        RawSegment unusual =
                new RawSegment("IBE", null, "IBE1", "BOG", "MAD", "2027-01-21T15:35", "2027-01-22T08:20", null);
        List<Offer> ignav = List.of(
                shown(IGNAV, "ign-1", "10", slice(645, OUT)),
                shown(IGNAV, "ign-2", "12", slice(645, BACK)),
                shown(IGNAV, "ign-3", "10", new RawSlice("BOG", "MAD", 645, List.of(unusual))));
        List<Offer> serpApi = List.of(
                shown(SERPAPI, "serp-1", "10", slice(645, OUT)), shown(SERPAPI, "serp-2", "12", slice(645, BACK)));
        List<Offer> air = List.of(shown(SKYROUTE_AIR, "air", "10", slice(645, "SR1@2027-01-21T15:35")));

        List<Offer> expected = answer(ignav, serpApi, air);

        assertThat(expected).hasSize(4);
        assertThat(List.of(
                        answer(ignav, air, serpApi),
                        answer(serpApi, ignav, air),
                        answer(serpApi, air, ignav),
                        answer(air, ignav, serpApi),
                        answer(air, serpApi, ignav)))
                .allSatisfy(answer -> assertThat(answer).isEqualTo(expected));
    }

    @SafeVarargs
    private static List<Offer> answer(List<Offer>... sites) {
        List<Offer> offers = Stream.of(sites).flatMap(List::stream).toList();
        return BestScore.order(OfferGrouping.of(offers).cards(), new BestWeights(60, 30, 10));
    }

    @ParameterizedTest
    @ValueSource(ints = {600, 6_000})
    void manyOffersAreGroupedByKeyAndNotByComparingEachWithEach(int count) {
        List<Offer> offers = IntStream.range(0, count)
                .mapToObj(i -> shown(
                        Provider.values()[i % 3], "o" + i, "10", slice(645, "IB" + (1 + i / 3) + "@2027-01-21T15:35")))
                .toList();

        assertThat(OfferGrouping.of(offers).cards())
                .hasSize(count / 3)
                .allSatisfy(card -> assertThat(card.alsoAvailableAt()).hasSize(2));
    }

    private static List<Provider> sites(List<Offer> offers) {
        return OfferGrouping.of(offers).cards().getFirst().alsoAvailableAt().stream()
                .map(OtherSite::provider)
                .toList();
    }
}
