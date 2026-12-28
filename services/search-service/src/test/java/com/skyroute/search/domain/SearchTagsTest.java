package com.skyroute.search.domain;

import static com.skyroute.search.domain.Provider.IGNAV;
import static com.skyroute.search.domain.Provider.SERPAPI;
import static com.skyroute.search.domain.ShownOffers.shown;
import static com.skyroute.search.domain.ShownOffers.slice;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** BR5.1, BR5.2, BR5.4, BR5.5: which offers stand out, and what decides between equal ones. */
class SearchTagsTest {

    private static final BestWeights WEIGHTS = new BestWeights(60, 30, 10);

    @Test
    void namesTheCheapestTheFastestAndTheFirstOffer() {
        Offer cheap = shown(IGNAV, "cheap", "700", slice(1500, "IB1@2027-01-21T08:00", "IB2@2027-01-21T18:00"));
        Offer fast = shown(SERPAPI, "fast", "2000", slice(600, "IB3@2027-01-21T08:00"));
        Offer best = shown(IGNAV, "best", "800", slice(660, "IB4@2027-01-21T08:00"));

        SearchTags tags = tags(cheap, fast, best);

        assertThat(tags.cheapest()).isEqualTo(cheap.offerId());
        assertThat(tags.fastest()).isEqualTo(fast.offerId());
        assertThat(tags.best()).isEqualTo(best.offerId());
    }

    @Test
    void theSamePriceIsDecidedByStopsThenDepartureThenOfferId() {
        Offer withStop = shown(IGNAV, "0-stop", "700", slice(600, "IB1@2027-01-21T06:00", "IB2@2027-01-21T09:00"));
        Offer late = shown(IGNAV, "1-late", "700", slice(900, "IB3@2027-01-21T09:00"));
        Offer early = shown(IGNAV, "3-early", "700", slice(900, "IB4@2027-01-21T08:00"));
        Offer twin = shown(IGNAV, "2-twin", "700", slice(900, "IB5@2027-01-21T08:00"));

        assertThat(tags(withStop, late).cheapest()).isEqualTo(late.offerId());
        assertThat(tags(withStop, late, early).cheapest()).isEqualTo(early.offerId());
        assertThat(tags(withStop, late, early, twin).cheapest()).isEqualTo(twin.offerId());
    }

    @Test
    void theSameDurationIsDecidedByStopsThenDepartureThenOfferId() {
        Offer withStop = shown(IGNAV, "0-stop", "500", slice(600, "IB1@2027-01-21T06:00", "IB2@2027-01-21T09:00"));
        Offer late = shown(IGNAV, "1-late", "600", slice(600, "IB3@2027-01-21T09:00"));
        Offer early = shown(IGNAV, "3-early", "900", slice(600, "IB4@2027-01-21T08:00"));
        Offer twin = shown(IGNAV, "2-twin", "950", slice(600, "IB5@2027-01-21T08:00"));

        assertThat(tags(withStop, late).fastest()).isEqualTo(late.offerId());
        assertThat(tags(withStop, late, early).fastest()).isEqualTo(early.offerId());
        assertThat(tags(withStop, late, early, twin).fastest()).isEqualTo(twin.offerId());
    }

    @Test
    void theFastestHasTheLowestSumOfBothDirections() {
        Offer quickOut =
                shown(IGNAV, "quick-out", "10", slice(100, "IB1@2027-01-21T08:00"), slice(500, "IB2@2027-01-28T08:00"));
        Offer even = shown(IGNAV, "even", "10", slice(290, "IB3@2027-01-21T08:00"), slice(300, "IB4@2027-01-28T08:00"));

        assertThat(tags(quickOut, even).fastest()).isEqualTo(even.offerId());
    }

    @Test
    void oneOfferHasTheThreeTags() {
        Offer only = shown(IGNAV, "only", "10", slice(100, "IB1@2027-01-21T08:00"));

        assertThat(tags(only)).isEqualTo(new SearchTags(only.offerId(), only.offerId(), only.offerId()));
    }

    @Test
    void anAnswerWithoutOffersHasNoTags() {
        assertThat(SearchTags.of(List.of())).isEmpty();
    }

    private static SearchTags tags(Offer... offers) {
        return SearchTags.of(BestScore.order(List.of(offers), WEIGHTS)).orElseThrow();
    }
}
