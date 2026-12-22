package com.skyroute.search.adapters.out.redis;

import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.search.domain.Passengers;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderOffer;
import com.skyroute.search.domain.StoredResult;
import com.skyroute.search.domain.TestData;
import com.skyroute.search.support.RedisContainers;
import com.skyroute.search.support.RedisTestClient;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** BR4.1 to BR4.5 and the stored form of a result, on a real Redis. */
class RedisStoredResultsAdapterTest {

    private static final String FINGERPRINT = "a".repeat(64);
    private static final String KEY = "search:v1:IGNAV:" + FINGERPRINT;
    private static final Duration HALF_AN_HOUR = Duration.ofMinutes(30);
    private static final StoredResult RESULT = new StoredResult(
            new Passengers(2, 1, 0),
            List.of(
                    TestData.offer("ign-1", "1000.50", "USD"),
                    TestData.offerDeparting("ign-2", "999", "2027-01-21T06:00")));

    private static RedisTestClient client;
    private static RedisStoredResultsAdapter results;

    @BeforeAll
    static void connect() {
        client = new RedisTestClient(RedisContainers.shared()).connected();
        results = new RedisStoredResultsAdapter(client.access);
    }

    @AfterAll
    static void disconnect() {
        client.close();
    }

    @BeforeEach
    void clear() {
        client.redis.delete(KEY);
    }

    @Test
    void readsBackExactlyWhatWasStored() throws Exception {
        store(RESULT, HALF_AN_HOUR);

        assertThat(results.read(Provider.IGNAV, FINGERPRINT)).contains(RESULT);
        // The amount is text in the stored form, never a floating-point number.
        assertThat(client.redis.opsForValue().get(KEY)).contains("\"formatVersion\":1", "\"amount\":\"1000.50\"");
    }

    @Test
    void anEmptyResultIsStoredToo() throws Exception {
        StoredResult empty = new StoredResult(new Passengers(1, 0, 0), List.of());
        store(empty, HALF_AN_HOUR);

        assertThat(results.read(Provider.IGNAV, FINGERPRINT)).contains(empty);
    }

    @Test
    void theEntryExpiresAfterItsDuration() throws Exception {
        store(RESULT, HALF_AN_HOUR);
        assertThat(client.redis.getExpire(KEY)).isBetween(1_795L, 1_800L);

        store(RESULT, Duration.ofMillis(100));
        Thread.sleep(200);
        assertThat(results.read(Provider.IGNAV, FINGERPRINT)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "not json",
                "null",
                "[]",
                "{}",
                "{\"formatVersion\":2,\"passengers\":{\"adults\":1,\"children\":0,\"infants\":0},\"offers\":[]}",
                "{\"formatVersion\":1,\"passengers\":null,\"offers\":[]}",
                "{\"formatVersion\":1,\"passengers\":{\"adults\":0,\"children\":0,\"infants\":0},\"offers\":[]}",
                "{\"formatVersion\":1,\"passengers\":{\"adults\":1,\"children\":0,\"infants\":0},\"offers\":[null]}",
                "{\"formatVersion\":1,\"passengers\":{\"adults\":1,\"children\":0,\"infants\":0},\"offers\":[{}]}"
            })
    void anUnreadableEntryOrAnotherVersionCountsAsAbsent(String stored) {
        client.redis.opsForValue().set(KEY, stored, HALF_AN_HOUR);

        assertThat(results.read(Provider.IGNAV, FINGERPRINT)).isEmpty();
    }

    @Test
    void aResultOverOneMegabyteIsNotStoredAndCountsAsAFailedStore() throws Exception {
        ProviderOffer offer = TestData.offer("i".repeat(256), "1000.00", "USD");
        double before = client.failures("store");

        store(new StoredResult(new Passengers(1, 0, 0), java.util.Collections.nCopies(2_500, offer)), HALF_AN_HOUR);

        assertThat(client.redis.hasKey(KEY)).isFalse();
        assertThat(client.failures("store")).isEqualTo(before + 1);
    }

    private static void store(StoredResult result, Duration duration) throws Exception {
        results.store(Provider.IGNAV, FINGERPRINT, result, duration).get(1, TimeUnit.SECONDS);
    }
}
