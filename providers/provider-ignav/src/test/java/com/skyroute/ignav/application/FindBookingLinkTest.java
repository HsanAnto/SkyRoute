package com.skyroute.ignav.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.ignav.domain.BookingToken;
import com.skyroute.ignav.domain.LinkCandidate;
import com.skyroute.ignav.domain.LinkCandidate.Direction;
import com.skyroute.ignav.domain.LinkCandidate.Precision;
import com.skyroute.ignav.domain.LinkCandidate.Seller;
import com.skyroute.ignav.domain.SafeLink;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The adapter's part of WF2: every end of a lookup gives one answer and one measurement. */
class FindBookingLinkTest {

    private static final BookingToken TOKEN = new BookingToken("token-1");
    private static final LinkCandidate AIRLINE_LINK = link(Seller.AIRLINE, "www.example.com/book");

    private final FakeIgnav ignav = new FakeIgnav();
    private final FindBookingLink find = new FindBookingLink(ignav, ignav, false);

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aSuitableLinkIsAnsweredWithTheRealCallFlagOfTheCall(boolean realCall) {
        ignav.realCall = realCall;
        ignav.options = new LinkOptions("USD", List.of(AIRLINE_LINK));

        BookingLinkResult result = (BookingLinkResult) find.find(TOKEN, 1);

        assertThat(result.realCall()).isEqualTo(realCall);
        assertThat(result.link().value()).isEqualTo("https://www.example.com/book");
        assertThat(ignav.asked).containsExactly("links token-1");
        assertThat(ignav.call())
                .returns(Operation.BOOKING_LINK, IgnavCall::operation)
                .returns(realCall, IgnavCall::realCall)
                .returns(CallResult.SUCCESS, IgnavCall::result);
    }

    @Test
    void noSuitableLinkIsAnAnswerAndTheRefusalsAreMeasured() {
        ignav.options = new LinkOptions(
                "USD", List.of(link(Seller.AGENCY, "www.example.com"), link(Seller.AIRLINE, "http://www.example.com")));

        assertNoLink();
        assertThat(ignav.call().skippedLinks()).isEqualTo(Map.of(SafeLink.Refusal.NOT_HTTPS, 1));
    }

    @Test
    void theAgencySettingReachesTheChoice() {
        ignav.options = new LinkOptions("USD", List.of(link(Seller.AGENCY, "www.example.com/agency")));

        BookingLinkResult result = (BookingLinkResult) new FindBookingLink(ignav, ignav, true).find(TOKEN, 1);

        assertThat(result.link()).isNotNull();
    }

    @Test
    void aRoundTripNeedsALinkForBothDirections() {
        ignav.options = new LinkOptions("USD", List.of(AIRLINE_LINK));

        assertThat(((BookingLinkResult) find.find(TOKEN, 2)).link()).isNull();
    }

    @Test
    void anItineraryWithoutLinksIsAnAnswer() {
        ignav.answersError(404, IgnavCode.ITINERARY_NOT_FOUND);

        assertNoLink();
    }

    @Test
    void anUnknownTokenMeansTheOfferIsGoneAndTheRealCallCounts() {
        ignav.realCall = true;
        ignav.answersError(404, IgnavCode.IGNAV_ID_NOT_FOUND);

        assertThat(find.find(TOKEN, 1)).isEqualTo(new OfferGone(true));
        assertThat(ignav.call().result()).isEqualTo(CallResult.GONE);
    }

    @ParameterizedTest
    @CsvSource({
        "400, UNKNOWN,             REFUSED",
        "401, UNKNOWN,             OWNER_NEEDED",
        "429, UNKNOWN,             OWNER_NEEDED",
        "404, UNKNOWN,             REFUSED",
        "404, ROUTE_NOT_FOUND,     REFUSED",
        "424, UNSUPPORTED_SEARCH,  REFUSED",
        "424, IGNAV_ID_NOT_FOUND,  REFUSED",
        "302, UNKNOWN,             REFUSED",
        "503, UNKNOWN,             REFUSED"
    })
    void everyOtherStatusIsAFailureThatCountsBecauseItWasSent(int status, IgnavCode code, CallResult result) {
        ignav.realCall = true;
        ignav.answersError(status, code);

        assertThat(find.find(TOKEN, 1)).isEqualTo(new ProviderFailure(true));
        assertThat(ignav.call().result()).isEqualTo(result);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void anUnreadableAnswerCountsOnlyInRealMode(boolean realCall) {
        ignav.failure = IgnavAnswer.unreadable(realCall);

        assertThat(find.find(TOKEN, 1)).isEqualTo(new ProviderFailure(realCall));
        assertThat(ignav.call().result()).isEqualTo(CallResult.UNREADABLE);
    }

    @Test
    void aCallThatWasSentCountsAndOneThatNeverLeftDoesNot() {
        ignav.failure = IgnavAnswer.timeout(true);
        assertThat(find.find(TOKEN, 1)).isEqualTo(new ProviderFailure(true));

        ignav.failure = IgnavAnswer.lost(true);
        assertThat(find.find(TOKEN, 2)).isEqualTo(new ProviderFailure(true));

        ignav.failure = IgnavAnswer.unreachable(true);
        assertThat(find.find(TOKEN, 1)).isEqualTo(new ProviderFailure(false));

        assertThat(ignav.measured)
                .extracting(IgnavCall::result)
                .containsExactly(CallResult.TIMEOUT, CallResult.CONNECTION_LOST, CallResult.UNREACHABLE);
        assertThat(ignav.measured)
                .extracting(IgnavCall::trip)
                .containsExactly(TripType.ONE_WAY, TripType.ROUND_TRIP, TripType.ONE_WAY);
    }

    private void assertNoLink() {
        assertThat(find.find(TOKEN, 1)).isEqualTo(new BookingLinkResult(false, null));
        assertThat(ignav.call().result()).isEqualTo(CallResult.EMPTY);
    }

    private static LinkCandidate link(Seller seller, String address) {
        return new LinkCandidate(Set.of(Direction.OUTBOUND), seller, Precision.EXACT_FLIGHT, null, address);
    }
}
