package com.skyroute.search.adapters.out.redis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.skyroute.search.application.BookingLinksPort.LinkKey;
import com.skyroute.search.application.BookingLinksPort.State;
import com.skyroute.search.application.BookingLinksPort.StoredOffer;
import com.skyroute.search.application.CallAuthorization;
import com.skyroute.search.application.CallResult;
import com.skyroute.search.application.LinkLookup;
import com.skyroute.search.application.LinkMetricsPort;
import com.skyroute.search.application.LiveCheck;
import com.skyroute.search.application.LookupClaim;
import com.skyroute.search.application.ProviderAnswer;
import com.skyroute.search.application.ProviderPausedException;
import com.skyroute.search.application.ProviderSearchPort;
import com.skyroute.search.application.RequestBookingLink;
import com.skyroute.search.application.Site;
import com.skyroute.search.application.StoreUnavailableException;
import com.skyroute.search.application.StoredLink;
import com.skyroute.search.domain.BookingLink;
import com.skyroute.search.domain.BookingToken;
import com.skyroute.search.domain.ClaimState;
import com.skyroute.search.domain.OfferId;
import com.skyroute.search.domain.Passengers;
import com.skyroute.search.domain.PressOutcome;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderProfile;
import com.skyroute.search.domain.QuotaPeriods;
import com.skyroute.search.domain.SearchRequest;
import com.skyroute.search.domain.StoredResult;
import com.skyroute.search.domain.TestData;
import com.skyroute.search.support.RedisContainers;
import com.skyroute.search.support.RedisTestClient;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** "One call for many presses" and "Claim scripts" of the security design, on a real Redis with two instances. */
class RedisBookingLinksAdapterTest {

    private static final String FINGERPRINT = "b".repeat(64);
    private static final String SEARCH_KEY = "search:v2:IGNAV:" + FINGERPRINT;
    private static final String NEWER = "11111111-2222-4333-8444-555555555555";
    private static final OfferId OFFER = new OfferId(Provider.IGNAV, "ign-001", FINGERPRINT);
    private static final LinkKey KEY = new LinkKey(OFFER, TestData.STORING_ID);
    private static final BookingLink LINK = new BookingLink("https://www.example.com/book");
    private static final Duration SIX_SECONDS = Duration.ofSeconds(6);
    private static final Duration LINK_TIMEOUT = Duration.ofMillis(1_000);

    private static RedisTestClient client;
    private static RedisTestClient otherClient;
    private static RedisBookingLinksAdapter links;
    private static RedisBookingLinksAdapter otherLinks;

    private Instant expiresAt;

    @BeforeAll
    static void connect() {
        client = new RedisTestClient(RedisContainers.shared()).connected();
        otherClient = new RedisTestClient(RedisContainers.shared()).connected();
        links = new RedisBookingLinksAdapter(client.access);
        otherLinks = new RedisBookingLinksAdapter(otherClient.access);
    }

    @AfterAll
    static void disconnect() {
        client.close();
        otherClient.close();
    }

    @BeforeEach
    void storeOneSearch() throws Exception {
        client.redis.delete(client.redis.keys("search:*"));
        client.redis.delete("quota:IGNAV");
        expiresAt = Instant.now().plusSeconds(600).truncatedTo(ChronoUnit.MILLIS);
        storeSearch(TestData.STORING_ID);
    }

    // ---- the adapter

    @Test
    void oneReadGivesTheSearchAndItsLink() throws Exception {
        assertThat(links.read(OFFER)).hasValueSatisfying(found -> {
            assertThat(found.search().storingId()).isEqualTo(TestData.STORING_ID);
            assertThat(found.link()).isNull();
        });

        find(LINK);

        assertThat(links.read(OFFER)).map(StoredOffer::link).contains(new StoredLink(TestData.STORING_ID, LINK));
        assertThat(links.read(new OfferId(Provider.IGNAV, "another", FINGERPRINT)))
                .map(StoredOffer::link)
                .isEmpty();
        client.redis.delete(SEARCH_KEY);
        assertThat(links.read(OFFER)).isEmpty();
    }

    @Test
    void anAnswerWithoutALinkIsStoredToo() throws Exception {
        links.take(KEY, "me", SIX_SECONDS);
        finish("me", PressOutcome.NONE, null);

        assertThat(links.read(OFFER)).map(StoredOffer::link).contains(new StoredLink(TestData.STORING_ID, null));
        assertThat(links.take(KEY, "next", SIX_SECONDS))
                .contains(new State(new StoredLink(TestData.STORING_ID, null), null));
    }

    @Test
    void theFirstPressTakesTheClaimAndTheNextOnesSeeIt() {
        assertThat(links.take(KEY, "first", SIX_SECONDS)).isEmpty();

        State seen = new State(null, new LookupClaim("first", ClaimState.RUNNING, null));
        assertThat(otherLinks.take(KEY, "second", SIX_SECONDS)).contains(seen);
        assertThat(otherLinks.follow(KEY)).isEqualTo(seen);
    }

    @ParameterizedTest
    @EnumSource(
            value = PressOutcome.class,
            names = {"PAUSED", "GONE", "FAILED", "NO_PLACE", "STORE_DOWN"})
    void howTheHolderEndedCanBeReadForFiveSeconds(PressOutcome outcome) throws Exception {
        links.take(KEY, "holder", SIX_SECONDS);

        finish("holder", outcome, null);

        LookupClaim ended = otherLinks.follow(KEY).claim();
        assertThat(PressOutcome.ofEndedClaim(ended.state(), ended.answer())).isEqualTo(outcome);
        assertThat(ended.answer() == null).isEqualTo(ended.state() != ClaimState.NOT_STARTED);
        assertThat(client.redis.getExpire(claimKey(), TimeUnit.MILLISECONDS)).isBetween(4_000L, 5_000L);
        assertThat(otherLinks.read(OFFER).isPresent())
                .as("only a forgotten offer")
                .isEqualTo(outcome != PressOutcome.GONE);
    }

    @Test
    void everyEntryHasAnExpiryAndALinkEndsWithItsSearch() throws Exception {
        links.take(KEY, "holder", SIX_SECONDS);
        assertThat(client.redis.getExpire(claimKey(), TimeUnit.MILLISECONDS)).isBetween(5_000L, 6_000L);

        finish("holder", PressOutcome.FOUND, LINK);

        assertThat(client.redis.hasKey(claimKey())).as("the link answers now").isFalse();
        assertThat(client.redis.getExpire(linkKey(), TimeUnit.MILLISECONDS))
                .isCloseTo(
                        client.redis.getExpire(SEARCH_KEY, TimeUnit.MILLISECONDS),
                        org.assertj.core.data.Offset.offset(200L));
        assertThat(client.redis.keys("search:*"))
                .allSatisfy(key -> assertThat(client.redis.getExpire(key)).isPositive());
    }

    @Test
    void theKeysHoldNeitherTheOfferIdNorTheToken() throws Exception {
        links.take(KEY, "holder", SIX_SECONDS);
        String claim = claimKey();
        finish("holder", PressOutcome.FOUND, LINK);

        assertThat(claim).matches("search:claim:v1:IGNAV:" + TestData.STORING_ID + ":[0-9a-f]{64}");
        assertThat(linkKey()).matches("search:link:v1:IGNAV:" + FINGERPRINT + ":[0-9a-f]{64}");
    }

    @Test
    void aDeadHoldersClaimEndsAndAnotherPressCanTakeIt() throws Exception {
        links.take(KEY, "dead", Duration.ofMillis(300));
        assertThat(links.take(KEY, "next", SIX_SECONDS)).isPresent();

        Thread.sleep(400);

        assertThat(links.follow(KEY)).isEqualTo(new State(null, null));
        assertThat(links.take(KEY, "next", SIX_SECONDS)).isEmpty();
    }

    @Test
    void aLateHolderDoesNotChangeTheClaimOfAnotherPress() throws Exception {
        links.take(KEY, "late", Duration.ofMillis(100));
        Thread.sleep(200);
        links.take(KEY, "current", SIX_SECONDS);

        finish("late", PressOutcome.FAILED, null);

        assertThat(links.follow(KEY).claim()).isEqualTo(new LookupClaim("current", ClaimState.RUNNING, null));
    }

    @Test
    void aLateHolderChangesNothingOfANewerSearch() throws Exception {
        links.take(KEY, "late", SIX_SECONDS);
        storeSearch(NEWER);
        LinkKey newer = new LinkKey(OFFER, NEWER);
        BookingLink newLink = new BookingLink("https://www.example.com/newer");
        links.take(newer, "current", SIX_SECONDS);
        links.finish(newer, "current", PressOutcome.FOUND, newLink, expiresAt).get(1, TimeUnit.SECONDS);

        finish("late", PressOutcome.FOUND, LINK);
        assertThat(links.read(OFFER)).map(StoredOffer::link).contains(new StoredLink(NEWER, newLink));

        links.take(KEY, "late again", SIX_SECONDS);
        finish("late again", PressOutcome.GONE, null);
        assertThat(links.read(OFFER)).as("only the same storing is discarded").isPresent();
    }

    @Test
    void aLinkOfAnEarlierStoringDoesNotStopANewLookup() throws Exception {
        find(LINK);
        storeSearch(NEWER);

        assertThat(links.take(new LinkKey(OFFER, NEWER), "me", SIX_SECONDS)).isEmpty();
    }

    @Test
    void anUnreadableLinkOrClaimCountsAsAbsent() throws Exception {
        find(LINK);
        client.redis.opsForValue().set(linkKey(), TestData.STORING_ID + "not json", SIX_SECONDS);
        assertThat(links.read(OFFER)).map(StoredOffer::link).isEmpty();

        client.redis
                .opsForValue()
                .set(
                        linkKey(),
                        TestData.STORING_ID + "{\"available\":true,\"bookingLink\":\"http://www.example.com\"}",
                        SIX_SECONDS);
        assertThat(links.read(OFFER)).map(StoredOffer::link).isEmpty();
    }

    // ---- the whole press over two instances

    @Test
    void fiftyPressesOverTwoInstancesMakeOneCallAndGetTheSameLink() throws Exception {
        for (int round = 0; round < 5; round++) {
            storeOneSearch();
            SlowProvider provider = new SlowProvider(LinkLookup.found(CallResult.REAL, LINK));

            List<Object> answers = press(50, provider, 1000);

            assertThat(provider.calls).hasValue(1);
            assertThat(answers).hasSize(50).allMatch(Optional.of(LINK)::equals);
            assertThat(client.hash("quota:IGNAV")).containsEntry("lifetime", "1");
        }
    }

    @ParameterizedTest
    @CsvSource({"GONE,   OfferGoneException", "FAILED, NoProviderAvailableException", "NONE,   Optional"})
    void everyWaitingPressGetsTheAnswerOfTheOneThatCalled(PressOutcome outcome, String answer) throws Exception {
        SlowProvider provider = new SlowProvider(
                switch (outcome) {
                    case GONE -> LinkLookup.gone(CallResult.FAILED);
                    case NONE -> LinkLookup.none(CallResult.REAL);
                    default -> LinkLookup.failed(CallResult.FAILED);
                });

        List<Object> answers = press(20, provider, 1000);

        assertThat(provider.calls).hasValue(1);
        assertThat(answers)
                .hasSize(20)
                .allSatisfy(
                        given -> assertThat(given.getClass().getSimpleName()).isEqualTo(answer));
    }

    @Test
    void atALimitEveryPressIsPausedAndNobodyCalls() throws Exception {
        client.redis.opsForHash().put("quota:IGNAV", "lifetime", "900");
        SlowProvider provider = new SlowProvider(LinkLookup.found(CallResult.REAL, LINK));

        assertThat(press(20, provider, 1000)).hasSize(20).allMatch(ProviderPausedException.class::isInstance);

        assertThat(provider.calls).hasValue(0);
        assertThat(client.hash("quota:IGNAV")).containsEntry("lifetime", "900");
    }

    @Test
    void withOneCallLeftSearchesAndPressesTogetherMakeOneCall() throws Exception {
        client.redis.opsForHash().put("quota:IGNAV", "lifetime", "899");
        SlowProvider provider = new SlowProvider(LinkLookup.found(CallResult.REAL, LINK));
        RedisQuotaAdapter quota = new RedisQuotaAdapter(otherClient.access);
        AtomicInteger searches = new AtomicInteger();
        CountDownLatch go = new CountDownLatch(1);

        // 25 searches do what every search does before its call: reserve.
        List<CompletableFuture<Void>> reservations = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            reservations.add(CompletableFuture.runAsync(
                    () -> {
                        await(go);
                        quota.reserve(profile(1000), QuotaPeriods.at(Instant.now()))
                                .reservation()
                                .ifPresent(reservation -> searches.incrementAndGet());
                    },
                    Thread::startVirtualThread));
        }
        go.countDown();
        List<Object> answers = press(25, provider, 1000);
        CompletableFuture.allOf(reservations.toArray(CompletableFuture[]::new)).join();

        assertThat(searches.get() + provider.calls.get()).isEqualTo(1);
        assertThat(answers).hasSize(25);
        assertThat(client.hash("quota:IGNAV")).containsEntry("lifetime", "900");
    }

    @Test
    void theClaimLivesLongerWhenTheLinkTimeLimitGrows() throws Exception {
        for (long timeout : new long[] {1_000, 3_500, 4_200}) {
            storeOneSearch();
            AtomicInteger left = new AtomicInteger();
            SlowProvider provider = new SlowProvider(LinkLookup.none(CallResult.SIMULATED)) {
                @Override
                void called() {
                    left.set(client.redis
                            .getExpire(claimKey(), TimeUnit.MILLISECONDS)
                            .intValue());
                }
            };

            useCase(links, client, provider, 1000, Duration.ofMillis(timeout)).press(OFFER.text());

            assertThat(left.get()).isBetween((int) timeout + 2_000, (int) timeout + 2_500);
        }
    }

    // ---- helpers

    /** Presses the same offer at the same moment, alternating between two instances of the service. */
    private static List<Object> press(int presses, SlowProvider provider, int lifetimeTotal) {
        CountDownLatch go = new CountDownLatch(1);
        RequestBookingLink first = useCase(links, client, provider, lifetimeTotal, LINK_TIMEOUT);
        RequestBookingLink second = useCase(otherLinks, otherClient, provider, lifetimeTotal, LINK_TIMEOUT);
        List<CompletableFuture<Object>> answers = new ArrayList<>();
        for (int i = 0; i < presses; i++) {
            RequestBookingLink instance = i % 2 == 0 ? first : second;
            answers.add(CompletableFuture.supplyAsync(
                    () -> {
                        await(go);
                        Object[] link = new Object[1];
                        Throwable refused = catchThrowable(() -> link[0] = instance.press(OFFER.text()));
                        return refused == null ? link[0] : refused;
                    },
                    Thread::startVirtualThread));
        }
        go.countDown();
        List<Object> given = answers.stream().map(CompletableFuture::join).toList();
        assertThat(given).noneMatch(StoreUnavailableException.class::isInstance);
        return given;
    }

    private static RequestBookingLink useCase(
            RedisBookingLinksAdapter links,
            RedisTestClient redis,
            ProviderSearchPort provider,
            int lifetimeTotal,
            Duration linkTimeout) {
        return new RequestBookingLink(
                List.of(new Site(profile(lifetimeTotal), provider)),
                links,
                new RedisQuotaAdapter(redis.access),
                new LinkMetricsPort() {
                    @Override
                    public Press measure(Provider measured, Supplier<Press> press) {
                        return press.get();
                    }
                },
                linkTimeout,
                Clock.systemUTC(),
                System::nanoTime,
                Thread::sleep,
                () -> UUID.randomUUID().toString());
    }

    private static ProviderProfile profile(int lifetimeTotal) {
        return new ProviderProfile(
                Provider.IGNAV, Duration.ofSeconds(4), Duration.ofMinutes(30), lifetimeTotal, 0, null, null, null, 90);
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void storeSearch(String storingId) throws Exception {
        StoredResult search = new StoredResult(
                storingId,
                expiresAt,
                TestData.REQUEST.passengers(),
                List.of(TestData.offerWithToken("ign-001", "10", "marker-token")));
        new RedisStoredResultsAdapter(client.access)
                .store(Provider.IGNAV, FINGERPRINT, search)
                .get(1, TimeUnit.SECONDS);
    }

    private void find(BookingLink link) throws Exception {
        links.take(KEY, "finder", SIX_SECONDS);
        finish("finder", PressOutcome.FOUND, link);
    }

    private void finish(String holder, PressOutcome outcome, BookingLink link) throws Exception {
        links.finish(KEY, holder, outcome, link, expiresAt).get(1, TimeUnit.SECONDS);
    }

    private static String claimKey() {
        return onlyKey("search:claim:*");
    }

    private static String linkKey() {
        return onlyKey("search:link:*");
    }

    private static String onlyKey(String pattern) {
        Set<String> keys = client.redis.keys(pattern);
        assertThat(keys).hasSizeLessThanOrEqualTo(1);
        return keys.isEmpty() ? "none" : keys.iterator().next();
    }

    /** The adapter of the provider: slow enough for every other press to arrive meanwhile. */
    private static class SlowProvider implements ProviderSearchPort {

        final AtomicInteger calls = new AtomicInteger();
        private final LinkLookup answer;

        SlowProvider(LinkLookup answer) {
            this.answer = answer;
        }

        void called() {}

        @Override
        public Optional<CallPlace> takePlace() {
            return Optional.of(new CallPlace() {
                @Override
                public ProviderAnswer search(SearchRequest request, CallAuthorization authorization, Duration limit) {
                    throw new AssertionError("a press never searches");
                }

                @Override
                public LinkLookup bookingLink(
                        BookingToken token, int slices, CallAuthorization authorization, Duration limit) {
                    calls.incrementAndGet();
                    called();
                    try {
                        Thread.sleep(300);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return answer;
                }

                @Override
                public LiveCheck liveOffer(
                        String id, Passengers passengers, CallAuthorization authorization, Duration limit) {
                    throw new AssertionError("a press never asks for an offer");
                }

                @Override
                public void close() {
                    // No place to free.
                }
            });
        }
    }
}
