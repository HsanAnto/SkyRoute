package com.skyroute.search.application;

import static com.skyroute.search.domain.TestData.offer;
import static com.skyroute.search.domain.TestData.offerWithToken;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.skyroute.search.domain.BookingLink;
import com.skyroute.search.domain.BookingToken;
import com.skyroute.search.domain.ClaimState;
import com.skyroute.search.domain.OfferId;
import com.skyroute.search.domain.Passengers;
import com.skyroute.search.domain.PressOutcome;
import com.skyroute.search.domain.PressOutcome.Answer;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderOffer;
import com.skyroute.search.domain.ProviderProfile;
import com.skyroute.search.domain.QuotaPeriods;
import com.skyroute.search.domain.SearchKey;
import com.skyroute.search.domain.SearchRequest;
import com.skyroute.search.domain.StoredResult;
import com.skyroute.search.domain.TestData;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** WF2 with fake ports: what a press does, in which order, and what is never done. */
class RequestBookingLinkTest {

    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final Instant EXPIRES = NOW.plus(Duration.ofMinutes(20));
    private static final Duration LINK_TIMEOUT = Duration.ofMillis(3_500);
    private static final String STORING = "storing-1";
    private static final String FINGERPRINT = new SearchKey(Provider.IGNAV, TestData.REQUEST).fingerprint();
    private static final OfferId OFFER_ID = new OfferId(Provider.IGNAV, "ign-001", FINGERPRINT);
    private static final OfferId SERPAPI_OFFER =
            new OfferId(Provider.SERPAPI, "serp-001", new SearchKey(Provider.SERPAPI, TestData.REQUEST).fingerprint());
    private static final BookingLink LINK = new BookingLink("https://www.example.com/book");

    private final List<String> events = new ArrayList<>();
    private final FakeProvider provider = new FakeProvider();
    private final FakeProvider serpApi = new FakeProvider();
    private final FakeProvider air = new FakeProvider();
    private final FakeLinks links = new FakeLinks();
    private final FakeQuota quota = new FakeQuota();
    private final FakeMetrics metrics = new FakeMetrics();
    private long nanos;

    private RequestBookingLink request = with(LINK_TIMEOUT);

    // ---- answers without a call

    @Test
    void aStoredLinkAnswersBeforeTheQuotaAndWithoutACall() {
        links.storedLink = new StoredLink(STORING, LINK);
        quota.reachedLimit = QuotaLimit.DAY;

        assertThat(press()).contains(LINK);

        assertThat(events).containsExactly("read");
        assertThat(metrics.last).isEqualTo("STORED waited=false");
    }

    @Test
    void aStoredAnswerWithoutALinkIsGivenAgainToo() {
        links.storedLink = new StoredLink(STORING, null);

        assertThat(press()).isEmpty();
        assertThat(events).containsExactly("read");
        assertThat(metrics.last).isEqualTo("STORED waited=false");
    }

    @Test
    void aLinkOfAnEarlierStoringOfTheSearchIsNotUsed() {
        links.storedLink = new StoredLink("another-storing", LINK);
        provider.lookup = LinkLookup.none(CallResult.SIMULATED);

        assertThat(press()).isEmpty();
        assertThat(events).contains("call token-1 slices=1");
    }

    @Test
    void anOfferThatAlreadyHasALinkAnswersIt() {
        links.search = storedWith(offer("ign-001", "10", "USD"));

        assertThat(press().orElseThrow().value()).isEqualTo("https://www.example.com/book/1");
        assertThat(events).containsExactly("read");
        assertThat(metrics.last).isEqualTo("STORED waited=false");
    }

    @Test
    void anOfferWithNeitherALinkNorATokenHasNone() {
        links.search = storedWith(TestData.offerDeparting("ign-001", "10", "2027-01-21T09:00"));

        assertThat(press()).isEmpty();
        assertThat(events).containsExactly("read");
        assertThat(metrics.last).isEqualTo("NONE waited=false");
    }

    @Test
    void aGoneSearchOrAnOfferItDoesNotHoldIsGone() {
        links.search = null;
        assertThatThrownBy(this::press).isInstanceOf(OfferGoneException.class);

        links.search = storedWith(offerWithToken("another", "10", "token-1"));
        assertThatThrownBy(this::press).isInstanceOf(OfferGoneException.class);

        assertThat(events).containsExactly("read", "read");
        assertThat(metrics.last).isEqualTo("GONE waited=false");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-an-id"})
    void aTextThatIsNotAnOfferIdIsNotFoundAndNotCounted(String text) {
        assertThatThrownBy(() -> request.press(text)).isInstanceOf(OfferNotFoundException.class);

        // Never stored, so it has no link to ask for, whatever its ID says.
        assertThatThrownBy(() -> request.press(new OfferId(Provider.SKYROUTE_AIR, "x", FINGERPRINT).text()))
                .isInstanceOf(OfferNotFoundException.class);
        assertThatThrownBy(() -> request.press(new OfferId(Provider.IGNAV, "x", null).text()))
                .isInstanceOf(OfferNotFoundException.class);
        assertThat(events).isEmpty();
        assertThat(metrics.last).isNull();
    }

    @Test
    void anOfferOfASiteThatIsSwitchedOffIsNotFound() {
        RequestBookingLink onlyIgnav = with(LINK_TIMEOUT, List.of(new Site(FakeSite.ignav(), provider)));

        assertThatThrownBy(() -> onlyIgnav.press(SERPAPI_OFFER.text())).isInstanceOf(OfferNotFoundException.class);
        assertThat(events).isEmpty();
    }

    /** The ID of another site of a card works like the ID of a card (BR4.3). */
    @Test
    void theSiteOfTheOfferIsAskedAndItsAllowanceIsUsed() {
        links.expected = SERPAPI_OFFER;
        links.search = storedWith(offerWithToken("serp-001", "10", "token-9"));

        assertThat(request.press(SERPAPI_OFFER.text())).contains(LINK);

        assertThat(events).contains("call token-9 slices=1");
        assertThat(serpApi.authorization).isEqualTo(new Reservation(Provider.SERPAPI, QuotaPeriods.at(NOW)));
        assertThat(quota.settled).isEqualTo(serpApi.authorization);
        assertThat(provider.authorization).isNull();
        assertThat(metrics.provider).isEqualTo(Provider.SERPAPI);
    }

    // ---- the press that makes the call

    @Test
    void itTakesTheClaimAPlaceAndAReservationBeforeTheCallAndSettlesAndFinishesAfterIt() {
        assertThat(press()).contains(LINK);

        assertThat(events)
                .containsExactly(
                        "read",
                        "take holder-1 for PT6S",
                        "place",
                        "reserve",
                        "call token-1 slices=1",
                        "place closed",
                        "settle REAL",
                        "finish holder-1 FOUND " + LINK.value() + " until " + EXPIRES);
        assertThat(provider.authorization).isEqualTo(new Reservation(Provider.IGNAV, QuotaPeriods.at(NOW)));
        assertThat(quota.settled).isEqualTo(provider.authorization);
        assertThat(metrics.last).isEqualTo("FOUND waited=false");
    }

    @Test
    void aRoundTripAsksForALinkForBothDirections() {
        links.search = storedWith(TestData.roundTripWithToken("ign-001", "10", "token-1"));

        press();

        assertThat(events).contains("call token-1 slices=2");
    }

    @Test
    void noSuitableLinkIsAnAnswerAndIsStored() {
        provider.lookup = LinkLookup.none(CallResult.SIMULATED);

        assertThat(press()).isEmpty();

        assertThat(events).endsWith("settle SIMULATED", "finish holder-1 NONE null until " + EXPIRES);
        assertThat(metrics.last).isEqualTo("NONE waited=false");
    }

    @Test
    void anOfferIgnavForgotIsGoneAndItsSearchIsDiscarded() {
        provider.lookup = LinkLookup.gone(CallResult.FAILED);

        assertThatThrownBy(this::press).isInstanceOf(OfferGoneException.class);

        assertThat(events).endsWith("settle FAILED", "finish holder-1 GONE null until " + EXPIRES);
        assertThat(metrics.last).isEqualTo("GONE waited=false");
    }

    @Test
    void everyFailureOfTheCallIsSettledByWhatItWas() {
        for (LinkLookup failure : List.of(
                LinkLookup.failed(CallResult.FAILED),
                LinkLookup.failed(CallResult.NEVER_SENT),
                LinkLookup.failed(CallResult.UNCERTAIN),
                LinkLookup.failed(CallResult.REAL))) {
            events.clear();
            provider.lookup = failure;

            assertThatThrownBy(this::press).isInstanceOf(NoProviderAvailableException.class);

            assertThat(events)
                    .contains("settle " + failure.callResult())
                    .last()
                    .asString()
                    .contains(" FAILED null until " + EXPIRES);
            assertThat(metrics.last).isEqualTo("FAILED waited=false");
        }
    }

    @ParameterizedTest
    @EnumSource(QuotaLimit.class)
    void atALimitTheProviderIsPausedAndNotCalled(QuotaLimit limit) {
        quota.reachedLimit = limit;

        assertThatThrownBy(this::press).isInstanceOf(ProviderPausedException.class);

        assertThat(events)
                .containsExactly(
                        "read",
                        "take holder-1 for PT6S",
                        "place",
                        "reserve",
                        "place closed",
                        "finish holder-1 PAUSED null until " + EXPIRES);
        assertThat(metrics.last).isEqualTo("PAUSED waited=false");
    }

    @Test
    void withoutAFreePlaceNothingIsReserved() {
        provider.full = true;

        assertThatThrownBy(this::press).isInstanceOf(NoProviderAvailableException.class);

        assertThat(events)
                .containsExactly(
                        "read", "take holder-1 for PT6S", "place", "finish holder-1 NO_PLACE null until " + EXPIRES);
        assertThat(metrics.last).isEqualTo("NO_PLACE waited=false");
    }

    @Test
    void anUnexpectedErrorStillEndsTheClaimAndKeepsTheReservation() {
        provider.error = new IllegalStateException("a bug");

        assertThatThrownBy(this::press).isSameAs(provider.error);

        assertThat(events).endsWith("place closed", "finish holder-1 FAILED null until " + EXPIRES);
        assertThat(events).noneMatch(event -> event.startsWith("settle"));
    }

    // ---- the store fails

    @Test
    void withTheStoreDownAtTheReadOrTheClaimThereIsNoCall() {
        links.readDown = true;
        assertThatThrownBy(this::press).isInstanceOf(StoreUnavailableException.class);

        links.readDown = false;
        links.takeDown = true;
        assertThatThrownBy(this::press).isInstanceOf(StoreUnavailableException.class);

        assertThat(events).containsExactly("read", "read", "take holder-1 for PT6S");
        assertThat(metrics.last).isEqualTo("STORE_DOWN waited=false");
    }

    @Test
    void withTheStoreDownAtTheReservationThereIsNoCallAndTheClaimSaysSo() {
        quota.down = true;

        assertThatThrownBy(this::press).isInstanceOf(StoreUnavailableException.class);

        assertThat(events).endsWith("reserve", "place closed", "finish holder-1 STORE_DOWN null until " + EXPIRES);
        assertThat(metrics.last).isEqualTo("STORE_DOWN waited=false");
    }

    @Test
    void aFailureAfterTheCallStillGivesTheLink() {
        quota.settleFails = true;
        links.finishFails = true;

        assertThat(press()).contains(LINK);
        assertThat(metrics.last).isEqualTo("FOUND waited=false");
    }

    // ---- the press that finds another one running

    @Test
    void aLinkStoredBetweenTheReadAndTheClaimIsUsed() {
        links.taken = new BookingLinksPort.State(new StoredLink(STORING, LINK), null);

        assertThat(press()).contains(LINK);

        assertThat(events).containsExactly("read", "take holder-1 for PT6S");
        assertThat(metrics.last).isEqualTo("STORED waited=false");
    }

    @Test
    void itLooksEvery100MillisecondsAndGivesTheSameLinkWithoutACall() {
        links.taken = running();
        links.follows.add(running());
        links.follows.add(running());
        links.follows.add(new BookingLinksPort.State(new StoredLink(STORING, LINK), null));

        assertThat(press()).contains(LINK);

        assertThat(events).containsExactly("read", "take holder-1 for PT6S", "look 100", "look 200", "look 300");
        assertThat(metrics.last).isEqualTo("FOUND waited=true");
    }

    @Test
    void aWaitingPressGivesNoLinkWhenTheHolderFoundNone() {
        links.taken = running();
        links.follows.add(new BookingLinksPort.State(new StoredLink(STORING, null), null));

        assertThat(press()).isEmpty();
        assertThat(metrics.last).isEqualTo("NONE waited=true");
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                "PAUSED,      null,                  ProviderPausedException,      PAUSED",
                "GONE,        null,                  OfferGoneException,           GONE",
                "FAILED,      null,                  NoProviderAvailableException, FAILED",
                "NOT_STARTED, NO_PROVIDER_AVAILABLE, NoProviderAvailableException, NO_PLACE",
                "NOT_STARTED, SERVICE_UNAVAILABLE,   StoreUnavailableException,    STORE_DOWN"
            },
            nullValues = "null")
    void everyEndOfTheHolderIsAlsoTheAnswerOfTheWaitingPress(
            ClaimState state, Answer problem, String answer, PressOutcome outcome) {
        BookingLinksPort.State ended = new BookingLinksPort.State(null, new LookupClaim("other", state, problem));

        links.taken = running();
        links.follows.add(ended);
        assertThat(catchThrowable(this::press).getClass().getSimpleName()).isEqualTo(answer);
        assertThat(metrics.last).isEqualTo(outcome + " waited=true");

        // The claim of a lookup that just ended is read at once by a press that comes a moment later.
        events.clear();
        links.taken = ended;
        assertThat(catchThrowable(this::press).getClass().getSimpleName()).isEqualTo(answer);
        assertThat(events).containsExactly("read", "take holder-2 for PT6S");
    }

    @Test
    void aClaimThatDisappearsWithoutALinkIsAFailedLookup() {
        links.taken = running();
        links.follows.add(new BookingLinksPort.State(null, null));

        assertThatThrownBy(this::press).isInstanceOf(NoProviderAvailableException.class);
        assertThat(metrics.last).isEqualTo("FAILED waited=true");
    }

    @Test
    void aLinkOfANewerStoringDoesNotAnswerAWaitingPress() {
        links.taken = running();
        links.follows.add(new BookingLinksPort.State(new StoredLink("another-storing", LINK), null));

        assertThatThrownBy(this::press).isInstanceOf(NoProviderAvailableException.class);
    }

    @Test
    void theStoreFailingWhileItWaitsIsUnavailable() {
        links.taken = running();
        links.follows.add(running());
        links.followDownAt = 2;

        assertThatThrownBy(this::press).isInstanceOf(StoreUnavailableException.class);

        assertThat(events).containsExactly("read", "take holder-1 for PT6S", "look 100", "look 200");
        assertThat(metrics.last).isEqualTo("STORE_DOWN waited=true");
    }

    @ParameterizedTest
    @CsvSource({"3500, PT6S, 4300", "1000, PT3.5S, 1800", "3450, PT5.95S, 4250"})
    void theClaimAndTheLastLookFollowTheTimeLimitOfTheLink(long timeout, String claim, long lastLook) {
        request = with(Duration.ofMillis(timeout));
        links.taken = running();
        links.alwaysRunning = true;

        assertThatThrownBy(this::press).isInstanceOf(NoProviderAvailableException.class);

        assertThat(events).contains("take holder-1 for " + claim).endsWith("look " + lastLook);
        assertThat(events).doesNotContain("place");
        assertThat(metrics.last).isEqualTo("FAILED waited=true");
    }

    @Test
    void anInterruptedWaitEndsAsAFailedLookup() {
        links.taken = running();
        links.alwaysRunning = true;
        Thread.currentThread().interrupt();

        assertThatThrownBy(this::press).isInstanceOf(NoProviderAvailableException.class);

        assertThat(Thread.interrupted()).as("the interruption is kept").isTrue();
    }

    // ---- helpers

    private Optional<BookingLink> press() {
        return request.press(OFFER_ID.text());
    }

    private RequestBookingLink with(Duration linkTimeout) {
        return with(
                linkTimeout,
                List.of(
                        new Site(FakeSite.ignav(), provider),
                        new Site(FakeSite.serpApi(), serpApi),
                        new Site(FakeSite.skyRouteAir(), air)));
    }

    private RequestBookingLink with(Duration linkTimeout, List<Site> sites) {
        int[] presses = {0};
        return new RequestBookingLink(
                sites,
                links,
                quota,
                metrics,
                linkTimeout,
                Clock.fixed(NOW, ZoneOffset.UTC),
                () -> nanos,
                duration -> {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new InterruptedException();
                    }
                    nanos += duration.toNanos();
                },
                () -> "holder-" + ++presses[0]);
    }

    private static StoredResult storedWith(ProviderOffer offer) {
        return new StoredResult(STORING, EXPIRES, TestData.REQUEST.passengers(), List.of(offer));
    }

    private static BookingLinksPort.State running() {
        return new BookingLinksPort.State(null, new LookupClaim("other", ClaimState.RUNNING, null));
    }

    private final class FakeLinks implements BookingLinksPort {

        private StoredResult search = storedWith(offerWithToken("ign-001", "10", "token-1"));
        private OfferId expected = OFFER_ID;
        private StoredLink storedLink;
        /** What another press left; {@code null} when the claim is free. */
        private State taken;

        private final Deque<State> follows = new ArrayDeque<>();
        private boolean alwaysRunning;
        private int followDownAt;
        private int looks;
        private boolean readDown;
        private boolean takeDown;
        private boolean finishFails;

        @Override
        public Optional<StoredOffer> read(OfferId offerId) {
            events.add("read");
            assertThat(offerId).isEqualTo(expected);
            if (readDown) {
                throw new StoreUnavailableException("down", null);
            }
            return Optional.ofNullable(search).map(found -> new StoredOffer(found, storedLink));
        }

        @Override
        public Optional<State> take(LinkKey key, String holder, Duration runningFor) {
            events.add("take " + holder + " for " + runningFor);
            assertThat(key).isEqualTo(new LinkKey(expected, STORING));
            if (takeDown) {
                throw new StoreUnavailableException("down", null);
            }
            return Optional.ofNullable(taken);
        }

        @Override
        public State follow(LinkKey key) {
            events.add("look " + nanos / 1_000_000);
            looks++;
            if (looks == followDownAt) {
                throw new StoreUnavailableException("down", null);
            }
            return alwaysRunning ? running() : follows.remove();
        }

        @Override
        public CompletableFuture<Void> finish(
                LinkKey key, String holder, PressOutcome outcome, BookingLink link, Instant expiresAt) {
            events.add("finish " + holder + " " + outcome + " " + (link == null ? null : link.value()) + " until "
                    + expiresAt);
            return finishFails
                    ? CompletableFuture.failedFuture(new StoreUnavailableException("down", null))
                    : CompletableFuture.completedFuture(null);
        }
    }

    private final class FakeProvider implements ProviderSearchPort {

        private LinkLookup lookup = LinkLookup.found(CallResult.REAL, LINK);
        private RuntimeException error;
        private boolean full;
        private CallAuthorization authorization;

        @Override
        public Optional<CallPlace> takePlace() {
            events.add("place");
            if (full) {
                return Optional.empty();
            }
            return Optional.of(new CallPlace() {
                @Override
                public ProviderAnswer search(SearchRequest request, CallAuthorization given, Duration limit) {
                    throw new AssertionError("a press never searches");
                }

                @Override
                public LinkLookup bookingLink(BookingToken token, int slices, CallAuthorization given, Duration limit) {
                    events.add("call " + token.value() + " slices=" + slices);
                    authorization = given;
                    if (error != null) {
                        throw error;
                    }
                    return lookup;
                }

                @Override
                public LiveCheck liveOffer(String id, Passengers passengers, CallAuthorization given, Duration limit) {
                    throw new AssertionError("never asked live");
                }

                @Override
                public void close() {
                    events.add("place closed");
                }
            });
        }
    }

    private final class FakeQuota implements QuotaPort {

        private QuotaLimit reachedLimit;
        private boolean down;
        private boolean settleFails;
        private Reservation settled;

        @Override
        public QuotaDecision reserve(ProviderProfile profile, QuotaPeriods periods) {
            events.add("reserve");
            if (down) {
                throw new StoreUnavailableException("down", null);
            }
            return reachedLimit == null
                    ? QuotaDecision.reserved(new Reservation(profile.provider(), periods))
                    : QuotaDecision.refused(reachedLimit);
        }

        @Override
        public CompletableFuture<Void> settle(Reservation reservation, CallResult result) {
            events.add("settle " + result);
            settled = reservation;
            return settleFails
                    ? CompletableFuture.failedFuture(new StoreUnavailableException("down", null))
                    : CompletableFuture.completedFuture(null);
        }
    }

    private static final class FakeMetrics implements LinkMetricsPort {

        private String last;
        private Provider provider;

        @Override
        public Press measure(Provider asked, Supplier<Press> press) {
            provider = asked;
            Press ended = press.get();
            last = ended.outcome() + " waited=" + ended.waited();
            return ended;
        }
    }
}
