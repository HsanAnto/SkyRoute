package com.skyroute.ignav.application;

import static com.skyroute.ignav.domain.TestItineraries.oneWay;
import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.ignav.domain.Itinerary;
import com.skyroute.ignav.domain.LeftOutReason;
import com.skyroute.ignav.domain.TestItineraries;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** WF1: every end of a search gives one answer and one measurement ("Failures of Ignav", reliability-design.md). */
class SearchFaresTest {

    private static final ProviderSearchQuery QUERY = query(null);

    private final FakeIgnav ignav = new FakeIgnav();
    private final SearchFares search = new SearchFares(ignav, ignav);

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void offersCarryTheRealCallFlagOfTheCall(boolean realCall) {
        ignav.realCall = realCall;
        ignav.itineraries = List.of(oneWay("t1", "10"), oneWay("t2", "0"));

        ProviderSearchResult result = (ProviderSearchResult) search.search(QUERY);

        assertThat(result.realCall()).isEqualTo(realCall);
        assertThat(result.offers()).hasSize(1);
        assertThat(ignav.call())
                .returns(Operation.SEARCH, IgnavCall::operation)
                .returns(realCall, IgnavCall::realCall)
                .returns(CallResult.SUCCESS, IgnavCall::result)
                .returns(1, IgnavCall::offers)
                .returns(Map.of(LeftOutReason.PRICE, 1), IgnavCall::leftOut);
    }

    @Test
    void repeatedAndTooManyOffersAreLeftOutAndCounted() {
        List<Itinerary> many = new ArrayList<>();
        for (int i = 1; i <= 201; i++) {
            many.add(TestItineraries.withFlights(TestItineraries.flight("IB", String.valueOf(i))));
        }
        many.add(many.getFirst());
        ignav.itineraries = many;

        assertThat(((ProviderSearchResult) search.search(QUERY)).offers()).hasSize(200);

        assertThat(ignav.call().offers()).isEqualTo(200);
        assertThat(ignav.call().leftOut()).isEqualTo(Map.of(LeftOutReason.REPEATED, 1, LeftOutReason.OVER_LIMIT, 1));
    }

    @Test
    void aSearchWithAReturnDateNeedsItinerariesWithAWayBack() {
        ignav.itineraries = List.of(
                oneWay("t1", "10"),
                new Itinerary(
                        "t2",
                        "economy",
                        java.math.BigDecimal.TEN,
                        "USD",
                        TestItineraries.OUTBOUND,
                        TestItineraries.INBOUND));

        ProviderSearchResult result = (ProviderSearchResult) search.search(query(LocalDate.of(2027, 2, 1)));

        assertThat(result.offers())
                .singleElement()
                .satisfies(offer -> assertThat(offer.slices()).hasSize(2));
        assertThat(ignav.call().leftOut()).isEqualTo(Map.of(LeftOutReason.NO_RETURN, 1));
    }

    @Test
    void noItinerariesIsAnEmptyAnswer() {
        assertEmpty();
    }

    @ParameterizedTest
    @CsvSource({"404, ROUTE_NOT_FOUND", "424, UNSUPPORTED_SEARCH"})
    void anUnknownRouteOrAnUnsupportedSearchIsAnEmptyAnswer(int status, IgnavCode code) {
        ignav.answersError(status, code);

        assertEmpty();
        assertThat(ignav.call().status()).isEqualTo(status);
        assertThat(ignav.call().code()).isEqualTo(code);
    }

    @ParameterizedTest
    @CsvSource({
        "301, UNKNOWN,             REFUSED",
        "307, UNKNOWN,             REFUSED",
        "400, UNKNOWN,             REFUSED",
        "401, UNKNOWN,             OWNER_NEEDED",
        "402, UNKNOWN,             OWNER_NEEDED",
        "403, UNKNOWN,             OWNER_NEEDED",
        "429, UNKNOWN,             OWNER_NEEDED",
        "404, UNKNOWN,             REFUSED",
        "404, ITINERARY_NOT_FOUND, REFUSED",
        "404, IGNAV_ID_NOT_FOUND,  REFUSED",
        "404, UNSUPPORTED_SEARCH,  REFUSED",
        "424, UNKNOWN,             REFUSED",
        "424, ROUTE_NOT_FOUND,     REFUSED",
        "500, ROUTE_NOT_FOUND,     REFUSED",
        "503, UNKNOWN,             REFUSED"
    })
    void everyOtherStatusIsAFailureThatCountsBecauseItWasSent(int status, IgnavCode code, CallResult result) {
        ignav.realCall = true;
        ignav.answersError(status, code);

        assertThat(search.search(QUERY)).isEqualTo(new ProviderFailure(true));
        assertThat(ignav.call().result()).isEqualTo(result);
        assertThat(ignav.call().status()).isEqualTo(status);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void anUnreadableAnswerCountsOnlyInRealMode(boolean realCall) {
        ignav.realCall = realCall;
        ignav.failure = IgnavAnswer.unreadable(realCall);

        assertThat(search.search(QUERY)).isEqualTo(new ProviderFailure(realCall));
        assertThat(ignav.call().result()).isEqualTo(CallResult.UNREADABLE);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void itinerariesOfWhichNoneIsUsableAreAnUnreadableAnswer(boolean realCall) {
        ignav.realCall = realCall;
        ignav.itineraries = List.of(oneWay("t1", "0"), oneWay("", "1"));

        assertThat(search.search(QUERY)).isEqualTo(new ProviderFailure(realCall));
        assertThat(ignav.call().result()).isEqualTo(CallResult.UNREADABLE);
        assertThat(ignav.call().leftOut()).isEqualTo(Map.of(LeftOutReason.PRICE, 1, LeftOutReason.TOKEN, 1));
    }

    @Test
    void anElementThatIsNotAnItineraryIsLeftOut() {
        ignav.itineraries = FakeIgnav.none();

        assertThat(search.search(QUERY)).isEqualTo(new ProviderFailure(false));
        assertThat(ignav.call().leftOut()).isEqualTo(Map.of(LeftOutReason.UNREADABLE, 1));
    }

    @Test
    void aCallThatWasSentCountsAndOneThatNeverLeftDoesNot() {
        ignav.failure = IgnavAnswer.timeout(true);
        assertThat(search.search(QUERY)).isEqualTo(new ProviderFailure(true));

        ignav.failure = IgnavAnswer.lost(true);
        assertThat(search.search(QUERY)).isEqualTo(new ProviderFailure(true));

        ignav.failure = IgnavAnswer.unreachable(true);
        assertThat(search.search(QUERY)).isEqualTo(new ProviderFailure(false));

        assertThat(ignav.measured)
                .extracting(IgnavCall::result)
                .containsExactly(CallResult.TIMEOUT, CallResult.CONNECTION_LOST, CallResult.UNREACHABLE);
        assertThat(ignav.asked).as("one call for each search").hasSize(3);
    }

    @Test
    void aFailedCallToTheStandInNeverCounts() {
        for (IgnavAnswer<?> failure : List.of(
                IgnavAnswer.timeout(false),
                IgnavAnswer.lost(false),
                IgnavAnswer.unreachable(false),
                IgnavAnswer.error(false, 500, IgnavCode.UNKNOWN))) {
            ignav.failure = failure;
            assertThat(search.search(QUERY)).isEqualTo(new ProviderFailure(false));
        }
    }

    @Test
    void theTripTypeIsMeasuredAlsoWhenTheCallFails() {
        search.search(QUERY);
        search.search(query(LocalDate.of(2027, 2, 1)));
        ignav.failure = IgnavAnswer.timeout(true);
        search.search(query(LocalDate.of(2027, 2, 1)));

        assertThat(ignav.measured)
                .extracting(IgnavCall::trip)
                .containsExactly(TripType.ONE_WAY, TripType.ROUND_TRIP, TripType.ROUND_TRIP);
    }

    private void assertEmpty() {
        ignav.measured.clear();
        ignav.asked.clear();
        assertThat(search.search(QUERY)).isEqualTo(new ProviderSearchResult(false, List.of()));
        assertThat(ignav.call().result()).isEqualTo(CallResult.EMPTY);
        assertThat(ignav.call().offers()).isZero();
    }

    private static ProviderSearchQuery query(LocalDate returnDate) {
        return new ProviderSearchQuery("BOG", "MAD", LocalDate.of(2027, 1, 20), returnDate, 1, 0, 0, "ECONOMY", "USD");
    }
}
