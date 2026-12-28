package com.skyroute.search.adapters.out.redis;

import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.search.application.CallResult;
import com.skyroute.search.application.QuotaDecision;
import com.skyroute.search.application.QuotaLimit;
import com.skyroute.search.application.Reservation;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderProfile;
import com.skyroute.search.domain.QuotaPeriods;
import com.skyroute.search.support.RedisContainers;
import com.skyroute.search.support.RedisTestClient;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Group 5 of the rules and "Protecting the allowance" of the security design, on a real Redis. */
class RedisQuotaAdapterTest {

    private static final String KEY = "quota:IGNAV";
    private static final QuotaPeriods TODAY = QuotaPeriods.at(Instant.parse("2026-12-22T23:59:59Z"));
    private static final ProviderProfile PROFILE = profile(1000, null, 30, 30);
    private static final ProviderProfile TWO_ALREADY_USED = withCallsAlreadyUsed(2);

    private static RedisTestClient client;
    private static RedisQuotaAdapter quota;

    @BeforeAll
    static void connect() {
        client = new RedisTestClient(RedisContainers.shared()).connected();
        quota = new RedisQuotaAdapter(client.access);
    }

    @AfterAll
    static void disconnect() {
        client.close();
    }

    @BeforeEach
    void clearCounters() {
        client.redis.delete(KEY);
    }

    @Test
    void fiftyThreadsWithOneCallLeftMakeExactlyOneReservation() throws Exception {
        for (int round = 0; round < 5; round++) {
            client.redis.delete(KEY);
            counters("lifetime", "899");

            assertThat(reservationsOf50Threads(quota, quota, PROFILE)).isEqualTo(1);
            assertThat(client.hash(KEY)).containsEntry("lifetime", "900");
        }
    }

    @Test
    void twoInstancesOfTheServiceShareTheLimit() throws Exception {
        counters("lifetime", "899");
        try (RedisTestClient other = new RedisTestClient(RedisContainers.shared()).connected()) {
            assertThat(reservationsOf50Threads(quota, new RedisQuotaAdapter(other.access), PROFILE))
                    .isEqualTo(1);
        }
        assertThat(client.hash(KEY)).containsEntry("lifetime", "900");
    }

    @Test
    void aReservationCountsInEveryPeriodAndTheHashNeverExpires() {
        QuotaDecision decision = quota.reserve(PROFILE, TODAY);

        assertThat(decision.reservation()).contains(new Reservation(Provider.IGNAV, TODAY));
        // The month is counted although this provider has no monthly limit, so one can be added later.
        assertThat(client.hash(KEY)).isEqualTo(Map.of("lifetime", "1", "month:2026-12", "1", "day:2026-12-22", "1"));
        assertThat(client.redis.getExpire(KEY)).isEqualTo(-1);
    }

    @ParameterizedTest
    @CsvSource({
        "lifetime,          900, LIFETIME",
        "month:2026-12,     225, MONTH",
        "day:2026-12-22,    30,  DAY",
        "failed:2026-12-22, 30,  FAILED"
    })
    void aReachedLimitRefusesNamesItselfAndChangesNothing(String field, String used, QuotaLimit limit) {
        counters(field, used);

        QuotaDecision decision = quota.reserve(profile(1000, 250, 30, 30), TODAY);

        assertThat(decision.reservation()).isEmpty();
        assertThat(decision.reachedLimit()).isEqualTo(limit);
        assertThat(client.hash(KEY)).isEqualTo(Map.of(field, used));
    }

    @Test
    void theCallsAlreadyUsedCountInTheCutOffAndAreNeverWritten() {
        counters("lifetime", "897");

        assertThat(quota.reserve(TWO_ALREADY_USED, TODAY).reservation())
                .as("897 + 2 is under 900")
                .isPresent();
        QuotaDecision next = quota.reserve(TWO_ALREADY_USED, TODAY);

        assertThat(next.reservation()).as("898 + 2 is the cut-off").isEmpty();
        assertThat(next.reachedLimit()).isEqualTo(QuotaLimit.LIFETIME);
        assertThat(client.hash(KEY)).isEqualTo(Map.of("lifetime", "898", "month:2026-12", "1", "day:2026-12-22", "1"));
    }

    @Test
    void fiftyThreadsWithOneCallLeftAfterTheCallsAlreadyUsedMakeExactlyOneReservation() throws Exception {
        for (int round = 0; round < 5; round++) {
            client.redis.delete(KEY);
            counters("lifetime", "897");

            assertThat(reservationsOf50Threads(quota, quota, TWO_ALREADY_USED)).isEqualTo(1);
            assertThat(client.hash(KEY)).containsEntry("lifetime", "898");
        }
    }

    @ParameterizedTest
    @CsvSource({"900", "950"})
    void callsAlreadyUsedAtOrOverTheCutOffRefuseEveryCallAlsoWithoutACounter(int alreadyUsed) {
        QuotaDecision decision = quota.reserve(withCallsAlreadyUsed(alreadyUsed), TODAY);

        assertThat(decision.reachedLimit()).isEqualTo(QuotaLimit.LIFETIME);
        assertThat(client.hash(KEY)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
        "REAL, 6, 2",
        "SIMULATED,       5, 2",
        "NEVER_SENT,      5, 2",
        "FAILED,          5, 3",
        "UNCERTAIN,       6, 2"
    })
    void settlesEveryKindOfCallAsTheTableSays(CallResult result, String counted, String failed) throws Exception {
        counters("lifetime", "5", "month:2026-12", "5", "day:2026-12-22", "5", "failed:2026-12-22", "2");
        Reservation reservation = quota.reserve(PROFILE, TODAY).reservation().orElseThrow();

        settle(quota, reservation, result);

        assertThat(client.hash(KEY))
                .isEqualTo(Map.of(
                        "lifetime", counted,
                        "month:2026-12", counted,
                        "day:2026-12-22", counted,
                        "failed:2026-12-22", failed));
    }

    @Test
    void givingBackNeverGoesBelowZeroNorCreatesACounter() throws Exception {
        counters("lifetime", "0");

        settle(quota, new Reservation(Provider.IGNAV, TODAY), CallResult.SIMULATED);

        assertThat(client.hash(KEY)).isEqualTo(Map.of("lifetime", "0"));
    }

    @Test
    void aCallThatEndsAfterMidnightCorrectsThePeriodsItWasCountedIn() throws Exception {
        QuotaPeriods lastDay = QuotaPeriods.at(Instant.parse("2026-12-31T23:59:59Z"));
        QuotaPeriods newYear = QuotaPeriods.at(Instant.parse("2027-01-01T00:00:01Z"));
        Reservation before = quota.reserve(PROFILE, lastDay).reservation().orElseThrow();
        quota.reserve(PROFILE, newYear);

        settle(quota, before, CallResult.FAILED);

        assertThat(client.hash(KEY))
                .isEqualTo(Map.of(
                        "lifetime", "1",
                        "month:2026-12", "0",
                        "month:2027-01", "1",
                        "day:2026-12-31", "0",
                        "day:2027-01-01", "1",
                        "failed:2026-12-31", "1"));
    }

    @Test
    void endedPeriodsAreRemovedAndAtMostSevenCountersRemain() throws Exception {
        Instant day = Instant.parse("2026-12-20T12:00:00Z");
        for (int i = 0; i < 45; i++) {
            QuotaPeriods periods = QuotaPeriods.at(day.plus(Duration.ofDays(i)));
            Reservation reservation =
                    quota.reserve(PROFILE, periods).reservation().orElseThrow();
            settle(quota, reservation, i % 2 == 0 ? CallResult.FAILED : CallResult.REAL);
            quota.reserve(PROFILE, periods);
            settle(quota, reservation, CallResult.FAILED);

            assertThat(client.hash(KEY)).hasSizeLessThanOrEqualTo(7);
        }
        assertThat(client.hash(KEY))
                .containsOnlyKeys(
                        "lifetime",
                        "month:2027-01",
                        "month:2027-02",
                        "day:2027-02-01",
                        "day:2027-02-02",
                        "failed:2027-02-01",
                        "failed:2027-02-02");
    }

    @Test
    void thirtyFailedCallsStopTheThirtyFirstUntilTheNextDay() throws Exception {
        for (int i = 0; i < 30; i++) {
            settle(quota, quota.reserve(PROFILE, TODAY).reservation().orElseThrow(), CallResult.FAILED);
        }

        assertThat(quota.reserve(PROFILE, TODAY).reachedLimit()).isEqualTo(QuotaLimit.FAILED);
        assertThat(client.hash(KEY))
                .containsEntry("failed:2026-12-22", "30")
                .containsEntry("lifetime", "0")
                .containsEntry("day:2026-12-22", "0");
        QuotaPeriods tomorrow = QuotaPeriods.at(Instant.parse("2026-12-23T00:00:00Z"));
        assertThat(quota.reserve(PROFILE, tomorrow).reservation()).isPresent();
    }

    @Test
    void readsTheUseOfEachLimitForTheMeasurements() {
        counters("lifetime", "12", "day:2026-12-22", "3", "failed:2026-12-22", "2");

        assertThat(quota.used(Provider.IGNAV, TODAY))
                .isEqualTo(Map.of(
                        QuotaLimit.LIFETIME, 12L,
                        QuotaLimit.MONTH, 0L,
                        QuotaLimit.DAY, 3L,
                        QuotaLimit.FAILED, 2L));
    }

    private static int reservationsOf50Threads(
            RedisQuotaAdapter first, RedisQuotaAdapter second, ProviderProfile profile) throws InterruptedException {
        AtomicInteger reservations = new AtomicInteger();
        CountDownLatch go = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(50);
        for (int i = 0; i < 50; i++) {
            RedisQuotaAdapter instance = i % 2 == 0 ? first : second;
            Thread.ofPlatform().start(() -> {
                try {
                    go.await();
                    if (instance.reserve(profile, TODAY).reservation().isPresent()) {
                        reservations.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }
        go.countDown();
        assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
        return reservations.get();
    }

    private static void settle(RedisQuotaAdapter adapter, Reservation reservation, CallResult result) throws Exception {
        adapter.settle(reservation, result).get(1, TimeUnit.SECONDS);
    }

    private static void counters(String... fieldsAndValues) {
        for (int i = 0; i < fieldsAndValues.length; i += 2) {
            client.redis.opsForHash().put(KEY, fieldsAndValues[i], fieldsAndValues[i + 1]);
        }
    }

    /** 1,000 in total, so a cut-off of 900. */
    private static ProviderProfile withCallsAlreadyUsed(int alreadyUsed) {
        return new ProviderProfile(
                Provider.IGNAV, Duration.ofSeconds(3), Duration.ofMinutes(30), 1000, alreadyUsed, null, 30, 30, 90);
    }

    private static ProviderProfile profile(Integer lifetime, Integer monthly, Integer daily, Integer failed) {
        return new ProviderProfile(
                Provider.IGNAV, Duration.ofSeconds(3), Duration.ofMinutes(30), lifetime, 0, monthly, daily, failed, 90);
    }
}
