package com.skyroute.ignav.domain;

import static com.skyroute.ignav.domain.LinkCandidate.Direction.INBOUND;
import static com.skyroute.ignav.domain.LinkCandidate.Direction.OUTBOUND;
import static com.skyroute.ignav.domain.LinkCandidate.Precision.EXACT_FLIGHT;
import static com.skyroute.ignav.domain.LinkCandidate.Precision.SEARCH_RESULTS;
import static com.skyroute.ignav.domain.LinkCandidate.Seller.AGENCY;
import static com.skyroute.ignav.domain.LinkCandidate.Seller.AIRLINE;
import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.ignav.domain.LinkCandidate.Direction;
import com.skyroute.ignav.domain.LinkCandidate.Precision;
import com.skyroute.ignav.domain.LinkCandidate.Seller;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** BR4.1: one purchase for the whole trip, from the airline, the most precise first and then the cheapest. */
class LinkChoiceTest {

    @Test
    void aRoundTripNeedsOnePurchaseForBothDirections() {
        List<LinkCandidate> links = List.of(
                link("out", Set.of(OUTBOUND), AIRLINE, EXACT_FLIGHT, "1", "USD"),
                link("back", Set.of(INBOUND), AIRLINE, EXACT_FLIGHT, "1", "USD"),
                link("both", Set.of(OUTBOUND, INBOUND), AIRLINE, SEARCH_RESULTS, "900", "USD"));

        assertThat(chosen(LinkChoice.of(links, "USD", 2, false))).isEqualTo("both");
        assertThat(LinkChoice.of(links.subList(0, 2), "USD", 2, false).link()).isNull();
    }

    @Test
    void aOneWayTripNeedsTheOutboundDirection() {
        assertThat(LinkChoice.of(
                                List.of(link("back", Set.of(INBOUND), AIRLINE, EXACT_FLIGHT, "1", "USD")),
                                "USD",
                                1,
                                false)
                        .link())
                .isNull();
        assertThat(LinkChoice.of(List.of(link("none", Set.of(), AIRLINE, EXACT_FLIGHT, "1", "USD")), "USD", 1, false)
                        .link())
                .isNull();
    }

    @Test
    void onlyAStatedAirlineCountsUnlessAgenciesAreIncluded() {
        List<LinkCandidate> links = List.of(
                oneWay("agency", AGENCY, EXACT_FLIGHT, "1"),
                oneWay("unknown", null, EXACT_FLIGHT, "2"),
                oneWay("airline", AIRLINE, SEARCH_RESULTS, "3"));

        assertThat(chosen(LinkChoice.of(links, "USD", 1, false))).isEqualTo("airline");
        assertThat(chosen(LinkChoice.of(links, "USD", 1, true))).isEqualTo("agency");
        assertThat(LinkChoice.of(links.subList(0, 2), "USD", 1, false).link()).isNull();
    }

    @Test
    void theExactFlightComesBeforeACheaperListOfResults() {
        assertThat(chosen(LinkChoice.of(
                        List.of(
                                oneWay("results", AIRLINE, SEARCH_RESULTS, "1"),
                                oneWay("unknown", AIRLINE, null, "1"),
                                oneWay("exact", AIRLINE, EXACT_FLIGHT, "500")),
                        "USD",
                        1,
                        false)))
                .isEqualTo("exact");
    }

    @Test
    void thenTheLowestPriceAndThenTheOrderOfIgnav() {
        assertThat(chosen(LinkChoice.of(
                        List.of(
                                oneWay("dear", AIRLINE, EXACT_FLIGHT, "500"),
                                oneWay("first", AIRLINE, EXACT_FLIGHT, "99.90"),
                                oneWay("second", AIRLINE, EXACT_FLIGHT, "99.9")),
                        "USD",
                        1,
                        false)))
                .isEqualTo("first");
    }

    @Test
    void linksWithoutAPriceOrInAnotherCurrencyComeLast() {
        LinkCandidate euros = link("euros", Set.of(OUTBOUND), AIRLINE, EXACT_FLIGHT, "1", "EUR");
        LinkCandidate unpriced =
                new LinkCandidate(Set.of(OUTBOUND), AIRLINE, EXACT_FLIGHT, null, "https://www.example.com/unpriced");
        LinkCandidate dollars = oneWay("dollars", AIRLINE, EXACT_FLIGHT, "900");

        assertThat(chosen(LinkChoice.of(List.of(euros, unpriced, dollars), "USD", 1, false)))
                .isEqualTo("dollars");
        assertThat(chosen(LinkChoice.of(List.of(unpriced, euros), "USD", 1, false)))
                .isEqualTo("unpriced");
        assertThat(chosen(LinkChoice.of(List.of(unpriced, dollars), null, 1, false)))
                .isEqualTo("unpriced");
    }

    @Test
    void anUnsafeLinkIsSkippedWithItsReasonAndTheNextOneIsUsed() {
        LinkCandidate unsafe =
                new LinkCandidate(Set.of(OUTBOUND), AIRLINE, EXACT_FLIGHT, usd("1"), "http://www.example.com/unsafe");

        LinkChoice choice = LinkChoice.of(List.of(oneWay("safe", AIRLINE, EXACT_FLIGHT, "2"), unsafe), "USD", 1, false);

        assertThat(chosen(choice)).isEqualTo("safe");
        assertThat(choice.skipped()).isEqualTo(Map.of(SafeLink.Refusal.NOT_HTTPS, 1));
        assertThat(LinkChoice.of(List.of(unsafe), "USD", 1, false).link()).isNull();
        assertThat(unsafe.toString()).doesNotContain("example.com");
    }

    private static String chosen(LinkChoice choice) {
        return choice.link().value().substring("https://www.example.com/".length());
    }

    private static LinkCandidate oneWay(String name, Seller seller, Precision precision, String amount) {
        return link(name, Set.of(OUTBOUND), seller, precision, amount, "USD");
    }

    private static LinkCandidate link(
            String name, Set<Direction> legs, Seller seller, Precision precision, String amount, String currency) {
        return new LinkCandidate(
                legs,
                seller,
                precision,
                new Money(new BigDecimal(amount), currency),
                "https://www.example.com/" + name);
    }

    private static Money usd(String amount) {
        return new Money(new BigDecimal(amount), "USD");
    }
}
