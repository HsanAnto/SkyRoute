package com.skyroute.search.application;

import static com.skyroute.search.application.FakeSite.BUDGET;
import static com.skyroute.search.application.FakeSite.NOW;
import static com.skyroute.search.application.FakeSite.SERVER_ERROR;
import static com.skyroute.search.application.FakeSite.SIMULATED;
import static com.skyroute.search.domain.TestData.REQUEST;
import static com.skyroute.search.domain.TestData.offer;
import static com.skyroute.search.domain.TestData.rawOffer;
import static com.skyroute.search.domain.TestData.stored;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.skyroute.search.domain.LeftOutReason;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderProfile;
import com.skyroute.search.domain.ProviderStatus;
import com.skyroute.search.domain.QuotaPeriods;
import com.skyroute.search.domain.SearchKey;
import com.skyroute.search.domain.StoredResult;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The part of one site with fake ports (WF2): the order of store, circuit, place, reservation and call, every end of a
 * call, and the retry.
 */
class AskSiteTest {

    private final FakeSite site = new FakeSite(FakeSite.ignav());

    // ---- without a call

    @Test
    void aStoredResultAnswersBeforeTheCircuitAndTheAllowance() {
        site.results.stored = stored(NOW.plusSeconds(60), offer("ign-001", "1000.00", "USD"));
        site.circuit.open = true;
        site.quota.reachedLimit = QuotaLimit.LIFETIME;

        SiteAnswer answer = ask();

        assertThat(answer.run()).returns(ProviderStatus.OK, ProviderRun::status).returns(true, ProviderRun::fromCache);
        assertThat(answer.run().offers()).hasSize(1);
        assertThat(answer.stored()).isTrue();
        assertThat(site.events).containsExactly("read");
        assertThat(site.metrics.cacheReads).containsExactly(CacheRead.HIT);
        assertThat(site.metrics.observed).containsExactly("part OK");
        assertThat(answer.attempts()).isZero();
        assertThat(answer.run().received()).isZero();
    }

    @Test
    void anOpenCircuitRefusesBeforeThePlaceAndTheReservation() {
        site.circuit.open = true;

        assertThat(ask().run())
                .returns(ProviderStatus.CIRCUIT_OPEN, ProviderRun::status)
                .returns(OutcomeReason.CIRCUIT_OPEN, ProviderRun::reason);

        assertThat(site.events).containsExactly("read", "pass");
        assertThat(site.metrics.cacheReads).containsExactly(CacheRead.MISS);
        assertThat(site.metrics.observed).containsExactly("part CIRCUIT_OPEN");
    }

    @Test
    void withoutAFreePlaceThePassIsGivenBackAndNothingIsReserved() {
        site.provider.full = true;

        assertThat(ask().run())
                .returns(ProviderStatus.ERROR, ProviderRun::status)
                .returns(OutcomeReason.TOO_MANY_CALLS, ProviderRun::reason);

        assertThat(site.events).containsExactly("read", "pass", "place", "circuit given back");
    }

    @ParameterizedTest
    @EnumSource(QuotaLimit.class)
    void atALimitThePlaceAndThePassAreGivenBack(QuotaLimit limit) {
        site.quota.reachedLimit = limit;

        assertThat(ask().run())
                .returns(ProviderStatus.SKIPPED_QUOTA, ProviderRun::status)
                .returns(limit.reason(), ProviderRun::reason);

        assertThat(site.events)
                .containsExactly("read", "pass", "place", "reserve", "place closed", "circuit given back");
    }

    @Test
    void withTheStoreDownASiteWithALimitIsNotCalled() {
        site.results.down = true;
        site.quota.down = true;

        assertThat(ask().run())
                .returns(ProviderStatus.ERROR, ProviderRun::status)
                .returns(OutcomeReason.STORE_UNAVAILABLE, ProviderRun::reason);

        assertThat(site.events)
                .containsExactly("read", "pass", "place", "reserve", "place closed", "circuit given back");
        assertThat(site.metrics.cacheReads).containsExactly(CacheRead.ERROR);
    }

    @Test
    void aFailedReadAloneCountsAsNotStoredAndTheSiteIsAsked() {
        site.results.down = true;

        assertThat(ask().run().status()).isEqualTo(ProviderStatus.OK);
        assertThat(site.events).contains("reserve", "call");
    }

    // ---- one call

    @Test
    void takesPassPlaceAndReservationBeforeTheCallAndSettlesAndStoresAfterIt() {
        SiteAnswer answer = ask();

        assertThat(answer.run().status()).isEqualTo(ProviderStatus.OK);
        assertThat(answer.provider()).isEqualTo(Provider.IGNAV);
        assertThat(answer.stored()).isTrue();
        assertThat(answer.searchFingerprint())
                .isEqualTo(new SearchKey(Provider.IGNAV, REQUEST).fingerprint())
                .isEqualTo(site.results.readFingerprint);
        assertThat(site.events)
                .containsExactly(
                        "read",
                        "pass",
                        "place",
                        "reserve",
                        "call",
                        "circuit good",
                        "place closed",
                        "settle SIMULATED",
                        "store 1");
        assertThat(site.provider.authorizations).containsExactly(new Reservation(Provider.IGNAV, QuotaPeriods.at(NOW)));
        assertThat(site.provider.limits).containsExactly(BUDGET);
        assertThat(site.metrics.observed).containsExactly("call 1 OK", "part OK");
        assertThat(answer.attempts()).isEqualTo(1);
    }

    @Test
    void aSiteWithoutLimitsAndStoreIsAskedLiveAlsoWithTheStoreDown() {
        FakeSite air = new FakeSite(FakeSite.skyRouteAir());
        air.results.down = true;
        air.quota.down = true;

        SiteAnswer answer = ask(air);

        assertThat(answer.run().status()).isEqualTo(ProviderStatus.OK);
        assertThat(answer.stored()).isFalse();
        assertThat(answer.searchFingerprint()).isNull();
        assertThat(air.events).containsExactly("pass", "place", "call", "circuit good", "place closed");
        assertThat(air.provider.authorizations).singleElement().isInstanceOf(UnmeteredCall.class);
    }

    @Test
    void aCallToASiteWithALimitCannotBeMadeWithoutAReservation() {
        ProviderProfile metered = FakeSite.serpApi();

        assertThatThrownBy(() -> new UnmeteredCall(metered)).isInstanceOf(IllegalArgumentException.class);
    }

    /** Every row of "Every end of a call"; the last column says whether a fast one is repeated. */
    @ParameterizedTest
    @CsvSource({
        "NEVER_SENT, ERROR,   NOT_REACHABLE,   failed,     true",
        "UNCERTAIN,  ERROR,   CONNECTION_LOST, failed,     true",
        "REAL,       ERROR,   SERVER_ERROR,    failed,     true",
        "FAILED,     ERROR,   SERVER_ERROR,    failed,     true",
        "UNCERTAIN,  ERROR,   SERVER_ERROR,    failed,     true",
        "UNCERTAIN,  TIMEOUT, TIMEOUT,         failed,     false",
        "UNCERTAIN,  ERROR,   TOO_LARGE,       failed,     false",
        "UNCERTAIN,  ERROR,   UNREADABLE,      failed,     false",
        "FAILED,     ERROR,   UNREADABLE,      failed,     false",
        "UNCERTAIN,  ERROR,   OTHER_PROVIDER,  failed,     false",
        "FAILED,     ERROR,   REFUSED,         given back, false",
        "UNCERTAIN,  ERROR,   STOPPED,         given back, false"
    })
    void everyFailedEndHasItsOutcomeCircuitRetryAndSettlement(
            CallResult result, ProviderStatus status, OutcomeReason reason, String circuit, boolean retried) {
        ProviderAnswer failure = ProviderAnswer.failure(result, status, reason);
        site.reply(failure).reply(failure);

        SiteAnswer answer = ask();

        assertThat(answer.run())
                .returns(status, ProviderRun::status)
                .returns(reason, ProviderRun::reason)
                .returns(false, ProviderRun::fromCache);
        assertThat(answer.stored()).isFalse();
        assertThat(site.events)
                .startsWith("read", "pass", "place", "reserve", "call", "circuit " + circuit)
                .endsWith("place closed", "settle " + result)
                .noneMatch(event -> event.startsWith("store"));
        int calls = retried ? 2 : 1;
        assertThat(count("call")).isEqualTo(calls);
        assertThat(count("circuit " + circuit)).isEqualTo(calls);
        assertThat(count("settle " + result)).isEqualTo(calls);
        assertThat(site.quota.settled).hasSameSizeAs(site.quota.reservations);
        assertThat(answer.attempts()).isEqualTo(calls);
        assertThat(site.metrics.observed)
                .isEqualTo(
                        retried
                                ? List.of("call 1 " + status, "call 2 " + status, "part " + status)
                                : List.of("call 1 " + status, "part " + status));
    }

    @ParameterizedTest
    @EnumSource(
            value = CallResult.class,
            names = {"REAL", "SIMULATED", "UNCERTAIN"})
    void aSuccessIsSettledByWhatTheAdapterSaidAboutTheCall(CallResult result) {
        site.reply(ProviderAnswer.success(result, SIMULATED.offers()));

        assertThat(ask().run().status()).isEqualTo(ProviderStatus.OK);
        assertThat(site.events).contains("circuit good", "settle " + result, "store 1");
    }

    @Test
    void offersWithNoneUsableAreAFailureThatKeepsARealCallAndIsNotRepeated() {
        site.reply(ProviderAnswer.success(CallResult.REAL, List.of(rawOffer("bad", "0", "USD"))));

        assertThat(ask().run())
                .returns(ProviderStatus.ERROR, ProviderRun::status)
                .returns(OutcomeReason.NO_USABLE_OFFER, ProviderRun::reason);

        assertThat(site.events).contains("circuit failed", "settle REAL").doesNotContain("store 0", "wait 200");
    }

    @Test
    void noFlightsAreAGoodAnswerAndAreStored() {
        site.reply(ProviderAnswer.success(CallResult.SIMULATED, List.of()));

        SiteAnswer answer = ask();

        assertThat(answer.run().status()).isEqualTo(ProviderStatus.OK);
        assertThat(answer.run().offers()).isEmpty();
        assertThat(site.events).contains("circuit good", "store 0");
    }

    @Test
    void aBadOfferIsLeftOutAndOnlyTheUsableOnesAreStored() {
        site.reply(ProviderAnswer.success(
                CallResult.SIMULATED, List.of(rawOffer("bad", "0", "USD"), rawOffer("good", "10.00", "USD"))));

        SiteAnswer answer = ask();

        assertThat(answer.run().offers()).hasSize(1);
        assertThat(answer.run().received()).as("before the screening").isEqualTo(2);
        assertThat(answer.run().leftOut()).containsExactly(Map.entry(LeftOutReason.PRICE, 1));
        assertThat(site.events).contains("store 1");
    }

    @Test
    void everyStoringHasItsOwnIdAndKnowsItsEnd() {
        AskSite askSite = site.askSite();
        ask(askSite);
        StoredResult first = site.results.lastStored;
        ask(askSite);

        assertThat(first.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(30)));
        assertThat(first.passengers()).isEqualTo(REQUEST.passengers());
        assertThat(site.results.lastStored.storingId()).isNotEqualTo(first.storingId());
    }

    @Test
    void aFailedSettleOrStoreStillReturnsTheOffersAndSaysThatTheyAreNotStored() {
        site.quota.settleFails = true;
        site.results.storeFails = true;

        SiteAnswer answer = ask();

        assertThat(answer.run().offers()).hasSize(1);
        assertThat(answer.stored()).isFalse();
    }

    @Test
    void aResultThatIsTooLargeToStoreIsNotStored() {
        site.results.tooLarge = true;

        assertThat(ask().stored()).isFalse();
    }

    @Test
    void theTimeRunsFromTheStartOfTheSearchToTheEndOfTheCalls() {
        site.reply(Duration.ofMillis(1_200), SERVER_ERROR).reply(Duration.ofMillis(300), SIMULATED);
        long started = site.nanos.get() - Duration.ofMillis(50).toNanos();

        SiteAnswer answer =
                site.askSite().start(REQUEST, started, Runnable::run).join();

        assertThat(answer.latencyMs()).isEqualTo(50 + 1_200 + 200 + 300);
    }

    // ---- the retry

    @Test
    void aFastFailureIsSettledDuringTheWaitAndRepeatedOnceWithItsOwnPassAndReservation() {
        site.reply(Duration.ofMillis(500), SERVER_ERROR).reply(Duration.ofMillis(700), SIMULATED);

        SiteAnswer answer = ask();

        assertThat(answer.run()).returns(ProviderStatus.OK, ProviderRun::status).returns(null, ProviderRun::reason);
        assertThat(site.events)
                .containsExactly(
                        "read",
                        "pass",
                        "place",
                        "reserve",
                        "call",
                        "circuit failed",
                        "settle FAILED",
                        "wait 200",
                        "retry pass",
                        "reserve",
                        "call",
                        "circuit good",
                        "place closed",
                        "settle SIMULATED",
                        "store 1");
        assertThat(site.quota.settled).isEqualTo(site.quota.reservations).hasSize(2);
    }

    @ParameterizedTest
    @CsvSource({"1900, 2", "2000, 2", "2001, 1", "2100, 1"})
    void onlyAFailureWithin2SecondsIsRepeated(long millis, int calls) {
        site.reply(Duration.ofMillis(millis), SERVER_ERROR);

        assertThat(ask().run().status()).isEqualTo(calls == 2 ? ProviderStatus.OK : ProviderStatus.ERROR);
        assertThat(count("call")).isEqualTo(calls);
    }

    @Test
    void theSecondCallGetsOnlyTheTimeThatIsLeft() {
        site.reply(Duration.ofMillis(1_900), SERVER_ERROR);

        ask();

        assertThat(site.provider.limits).containsExactly(BUDGET, Duration.ofMillis(4_000 - 1_900 - 200));
    }

    @Test
    void thereIsNeverAThirdCall() {
        site.reply(SERVER_ERROR).reply(SERVER_ERROR);

        assertThat(ask().run().reason()).isEqualTo(OutcomeReason.SERVER_ERROR);
        assertThat(count("call")).isEqualTo(2);
        assertThat(count("circuit failed")).isEqualTo(2);
    }

    @Test
    void theOutcomeIsTheOneOfTheSecondCall() {
        site.reply(SERVER_ERROR)
                .reply(ProviderAnswer.failure(CallResult.UNCERTAIN, ProviderStatus.TIMEOUT, OutcomeReason.TIMEOUT));

        assertThat(ask().run().status()).isEqualTo(ProviderStatus.TIMEOUT);
        assertThat(site.events).contains("settle FAILED", "settle UNCERTAIN");
    }

    @Test
    void theTrialIsNeverRepeated() {
        site.circuit.trial = true;
        site.reply(SERVER_ERROR);

        assertThat(ask().run().status()).isEqualTo(ProviderStatus.ERROR);
        assertThat(count("call")).isEqualTo(1);
        assertThat(site.events).doesNotContain("wait 200");
    }

    @Test
    void aFailureThatOpensTheCircuitIsNotRepeated() {
        site.circuit.opensOnFailure = true;
        site.reply(SERVER_ERROR);

        assertThat(ask().run()).returns(ProviderStatus.ERROR, ProviderRun::status);
        assertThat(site.events).doesNotContain("wait 200", "retry pass");
    }

    @Test
    void aCircuitThatOpensDuringTheWaitLeavesTheFirstFailure() {
        site.reply(SERVER_ERROR);
        site.duringTheWait = () -> site.circuit.open = true;

        assertThat(ask().run().reason()).isEqualTo(OutcomeReason.SERVER_ERROR);

        assertThat(site.events).endsWith("settle FAILED", "wait 200", "retry pass", "place closed");
        assertThat(site.quota.reservations).hasSize(1);
    }

    @ParameterizedTest
    @EnumSource(QuotaLimit.class)
    void aLimitReachedBeforeTheSecondCallLeavesTheFirstFailure(QuotaLimit limit) {
        site.reply(SERVER_ERROR);
        site.quota.allowed = 1;
        site.quota.reachedLimit = limit;

        assertThat(ask().run())
                .returns(ProviderStatus.ERROR, ProviderRun::status)
                .returns(OutcomeReason.SERVER_ERROR, ProviderRun::reason);

        assertThat(site.events).endsWith("wait 200", "retry pass", "reserve", "circuit given back", "place closed");
        assertThat(count("call")).isEqualTo(1);
    }

    @Test
    void aStoreThatFailsBeforeTheSecondCallLeavesTheFirstFailure() {
        site.reply(SERVER_ERROR);
        site.quota.allowed = 1;
        site.quota.down = true;

        assertThat(ask().run().reason()).isEqualTo(OutcomeReason.SERVER_ERROR);
        assertThat(site.events).endsWith("reserve", "circuit given back", "place closed");
    }

    @Test
    void withNoTimeLeftTheSecondReservationIsGivenBackAndNothingIsCalled() {
        site.reply(SERVER_ERROR);
        site.duringTheWait = () -> site.nanos.addAndGet(BUDGET.toNanos());

        SiteAnswer answer = ask();

        assertThat(answer.run().reason()).isEqualTo(OutcomeReason.SERVER_ERROR);
        assertThat(answer.attempts()).isEqualTo(1);
        assertThat(count("call")).isEqualTo(1);
        assertThat(site.quota.settled).hasSameSizeAs(site.quota.reservations);
        assertThat(site.events).endsWith("circuit given back", "place closed");
    }

    @Test
    void aWaitThatIsStoppedHasTheFirstReservationSettledAndNoSecondOne() {
        site.reply(SERVER_ERROR);
        site.duringTheWait = () -> Thread.currentThread().interrupt();

        SiteAnswer answer = ask();

        assertThat(Thread.interrupted()).as("the interruption is kept").isTrue();
        assertThat(answer.run().reason()).isEqualTo(OutcomeReason.SERVER_ERROR);
        assertThat(site.events).endsWith("settle FAILED", "wait 200", "place closed");
    }

    @Test
    void aSiteWithoutALimitIsRepeatedWithoutReservations() {
        FakeSite air = new FakeSite(FakeSite.skyRouteAir());
        air.reply(SERVER_ERROR);

        assertThat(ask(air).run().status()).isEqualTo(ProviderStatus.OK);

        assertThat(air.events)
                .containsExactly(
                        "pass",
                        "place",
                        "call",
                        "circuit failed",
                        "wait 200",
                        "retry pass",
                        "call",
                        "circuit good",
                        "place closed");
    }

    // ---- an error of our own code

    @ParameterizedTest
    @ValueSource(strings = {"read", "pass", "place", "reserve", "call", "store 1"})
    void anUnexpectedErrorIsAnErrorOfThisSiteOnlyAndGivesBackWhatWasTaken(String step) {
        site.failAt(step);

        SiteAnswer answer = ask();

        assertThat(answer.run())
                .returns(ProviderStatus.ERROR, ProviderRun::status)
                .returns(OutcomeReason.UNEXPECTED, ProviderRun::reason);
        assertThat(answer.run().offers()).isEmpty();
        assertThat(site.metrics.unexpected)
                .singleElement()
                .satisfies(error -> assertThat(error).hasMessage("a bug at " + step));
        assertThat(count("place closed")).isEqualTo(taken("place", step));
        assertThat(site.events.stream().filter(event -> event.startsWith("circuit ")))
                .hasSize((int) taken("pass", step));
        assertThat(site.quota.settled).isEqualTo(site.quota.reservations);
    }

    @Test
    void anUnexpectedErrorOfACallIsNotCountedByTheCircuitAndKeepsTheReservation() {
        site.failAt("call");

        ask();

        assertThat(site.events)
                .containsExactly(
                        "read",
                        "pass",
                        "place",
                        "reserve",
                        "call",
                        "settle UNCERTAIN",
                        "place closed",
                        "circuit given back");
    }

    @Test
    void anUnexpectedErrorOfTheSecondCallKeepsItsReservationToo() {
        site.reply(SERVER_ERROR);
        site.duringTheWait = () -> site.failAt("call");

        SiteAnswer answer = ask();

        assertThat(answer.run().reason()).isEqualTo(OutcomeReason.UNEXPECTED);
        assertThat(answer.attempts())
                .as("the calls are known also after an error")
                .isEqualTo(2);
        assertThat(site.events).endsWith("call", "settle UNCERTAIN", "circuit given back", "place closed");
        assertThat(site.quota.settled).hasSize(2);
    }

    @Test
    void anErrorDuringTheWaitLeavesNothingOpen() {
        site.reply(SERVER_ERROR).failAt("wait 200");

        assertThat(ask().run().reason()).isEqualTo(OutcomeReason.UNEXPECTED);

        assertThat(site.events).endsWith("settle FAILED", "wait 200", "place closed");
        assertThat(site.quota.settled).isEqualTo(site.quota.reservations);
    }

    /** How often a step that needs ending was taken when the error came at {@code failed}. */
    private static long taken(String step, String failed) {
        List<String> order = List.of("read", "pass", "place", "reserve", "call", "store 1");
        return order.indexOf(step) < order.indexOf(failed) ? 1 : 0;
    }

    private long count(String event) {
        return site.events.stream().filter(event::equals).count();
    }

    private SiteAnswer ask() {
        return ask(site);
    }

    private static SiteAnswer ask(FakeSite site) {
        return ask(site.askSite());
    }

    private static SiteAnswer ask(AskSite site) {
        return site.start(REQUEST, 0, Runnable::run).join();
    }
}
