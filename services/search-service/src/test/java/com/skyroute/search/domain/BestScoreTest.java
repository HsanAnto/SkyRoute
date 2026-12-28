package com.skyroute.search.domain;

import static com.skyroute.search.domain.Provider.IGNAV;
import static com.skyroute.search.domain.Provider.SERPAPI;
import static com.skyroute.search.domain.Provider.SKYROUTE_AIR;
import static com.skyroute.search.domain.ShownOffers.ids;
import static com.skyroute.search.domain.ShownOffers.shown;
import static com.skyroute.search.domain.ShownOffers.slice;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** BR5.3, BR5.4: price, duration and stops against the best value of each, and an order that never changes. */
class BestScoreTest {

    private static final BestWeights WEIGHTS = new BestWeights(60, 30, 10);

    private static final Offer CHEAP_WITH_STOP =
            shown(IGNAV, "cheap", "800", slice(900, "IB1@2027-01-21T08:00", "IB2@2027-01-21T16:00"));
    private static final Offer FAST = shown(SERPAPI, "fast", "1000", slice(645, "IB6586@2027-01-21T15:35"));

    @Test
    void addsTheThreeWeightedQuotients() {
        BestScore score = BestScore.among(List.of(CHEAP_WITH_STOP, FAST), WEIGHTS);

        // 60 x 800/800 + 30 x 900/645 (1.395349) + 10 x (1 + 1)/(1 + 0)
        assertThat(score.of(CHEAP_WITH_STOP)).isEqualByComparingTo("121.860470");
        // 60 x 1000/800 + 30 x 645/645 + 10 x 1/1
        assertThat(score.of(FAST)).isEqualByComparingTo("115");
    }

    @Test
    void theWeightsDecideWhatIsBest() {
        List<Offer> offers = List.of(CHEAP_WITH_STOP, FAST);

        assertThat(ids(BestScore.order(offers, WEIGHTS))).containsExactly("fast", "cheap");
        assertThat(ids(BestScore.order(offers, new BestWeights(100, 0, 0)))).containsExactly("cheap", "fast");
        assertThat(ids(BestScore.order(offers, new BestWeights(0, 100, 0)))).containsExactly("fast", "cheap");
    }

    @Test
    void addsTheDurationsAndStopsOfBothDirections() {
        Offer roundTrip = shown(
                IGNAV,
                "a",
                "100",
                slice(100, "IB1@2027-01-21T08:00"),
                slice(200, "IB2@2027-01-28T08:00", "IB3@2027-01-28T10:00"));
        Offer other =
                shown(SERPAPI, "b", "100", slice(100, "IB4@2027-01-21T08:00"), slice(100, "IB5@2027-01-28T08:00"));

        // 60 + 30 x 300/200 + 10 x 2/1
        assertThat(BestScore.among(List.of(roundTrip, other), WEIGHTS).of(roundTrip))
                .isEqualByComparingTo("125");
    }

    @Test
    void eachQuotientIsRoundedHalfEvenToSixDecimals() {
        // 2000005/2000000 = 1.0000025 and 2000007/2000000 = 1.0000035: to the even neighbor, down and up.
        Offer lowest = shown(IGNAV, "a", "20000.00", slice(645, "IB1@2027-01-21T08:00"));
        Offer down = shown(IGNAV, "b", "20000.05", slice(645, "IB2@2027-01-21T08:00"));
        Offer up = shown(IGNAV, "c", "20000.07", slice(645, "IB3@2027-01-21T08:00"));
        BestScore score = BestScore.among(List.of(lowest, down, up), new BestWeights(100, 0, 0));

        assertThat(score.of(down)).isEqualByComparingTo("100.0002");
        assertThat(score.of(up)).isEqualByComparingTo("100.0004");
    }

    @Test
    void oneVeryExpensiveOfferDoesNotChangeTheScoresOfTheOthers() {
        Offer expensive = shown(SKYROUTE_AIR, "gold", "900000", slice(3000, "SR1@2027-01-21T08:00"));

        BestScore without = BestScore.among(List.of(CHEAP_WITH_STOP, FAST), WEIGHTS);
        BestScore with = BestScore.among(List.of(CHEAP_WITH_STOP, FAST, expensive), WEIGHTS);

        assertThat(with.of(CHEAP_WITH_STOP)).isEqualByComparingTo(without.of(CHEAP_WITH_STOP));
        assertThat(with.of(FAST)).isEqualByComparingTo(without.of(FAST));
        assertThat(ids(BestScore.order(List.of(expensive, CHEAP_WITH_STOP, FAST), WEIGHTS)))
                .containsExactly("fast", "cheap", "gold");
    }

    @Test
    void aPriceThatRoundsToZeroIsComparedAsTheSmallestAmount() {
        Offer nothing = shown(IGNAV, "zero", "0.001", slice(645, "IB1@2027-01-21T08:00"));
        Offer two = shown(IGNAV, "two", "0.02", slice(645, "IB2@2027-01-21T08:00"));
        BestScore score = BestScore.among(List.of(nothing, two), new BestWeights(100, 0, 0));

        assertThat(score.of(nothing)).isEqualByComparingTo("100");
        assertThat(score.of(two)).isEqualByComparingTo("200");
    }

    @Test
    void theSameScoreIsOrderedByDepartureAndThenByOfferId() {
        Offer late = shown(IGNAV, "late", "10", slice(645, "IB1@2027-01-21T09:00"));
        Offer early = shown(IGNAV, "early", "10", slice(645, "IB2@2027-01-21T08:00"));
        Offer twinA = shown(IGNAV, "twin-a", "10", slice(645, "IB3@2027-01-21T08:30"));
        Offer twinB = shown(IGNAV, "twin-b", "10", slice(645, "IB4@2027-01-21T08:30"));
        List<Offer> offers = List.of(late, twinB, early, twinA);

        assertThat(ids(BestScore.order(offers, WEIGHTS))).containsExactly("early", "twin-a", "twin-b", "late");
        assertThat(ids(BestScore.order(offers.reversed(), WEIGHTS)))
                .containsExactly("early", "twin-a", "twin-b", "late");
    }

    @Test
    void comparesThePricesAfterRounding() {
        // 1.001 and 1.002 USD both show as 1.00, so the departure decides.
        Offer late = shown(IGNAV, "late", "1.001", slice(645, "IB1@2027-01-21T09:00"));
        Offer early = shown(IGNAV, "early", "1.002", slice(645, "IB2@2027-01-21T08:00"));

        assertThat(ids(BestScore.order(List.of(late, early), WEIGHTS))).containsExactly("early", "late");
    }

    @Test
    void noOffersStayNoOffers() {
        assertThat(BestScore.order(List.of(), WEIGHTS)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"60, 30, 11", "60, 30, 9", "-1, 91, 10", "101, 0, -1"})
    void weightsAreFrom0To100AndAddUpTo100(int price, int duration, int stops) {
        assertThatIllegalArgumentException().isThrownBy(() -> new BestWeights(price, duration, stops));
    }
}
