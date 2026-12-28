package com.skyroute.search.adapters.out.redis;

import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.search.domain.OfferScreening;
import com.skyroute.search.domain.Passengers;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderOffer;
import com.skyroute.search.domain.RawOffer;
import com.skyroute.search.domain.RawOffer.RawSegment;
import com.skyroute.search.domain.RawOffer.RawSlice;
import com.skyroute.search.domain.StoredResult;
import com.skyroute.search.domain.TestData;
import com.skyroute.search.support.RedisContainers;
import com.skyroute.search.support.RedisTestClient;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** BR4.1 to BR4.5 of U2 and the stored form of a result, on a real Redis. */
class RedisStoredResultsAdapterTest {

    private static final String FINGERPRINT = "a".repeat(64);
    private static final String KEY = "search:v2:IGNAV:" + FINGERPRINT;
    private static final Duration HALF_AN_HOUR = Duration.ofMinutes(30);
    private static final Passengers PASSENGERS = new Passengers(2, 1, 0);
    private static final String START = TestData.STORING_ID + "{\"expiresAt\":\"2027-01-01T00:00:00Z\",";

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
        StoredResult result = result(
                HALF_AN_HOUR,
                List.of(
                        TestData.offer("ign-1", "1000.50", "USD"),
                        TestData.offerWithToken("ign-2", "1100", "marker-token"),
                        TestData.offerDeparting("ign-3", "999", "2027-01-21T06:00")));

        assertThat(store(result)).isTrue();

        assertThat(results.read(Provider.IGNAV, FINGERPRINT)).contains(result);
        // The ID of the storing comes first; the amount is text, never a floating-point number.
        assertThat(client.redis.opsForValue().get(KEY))
                .startsWith(TestData.STORING_ID + "{")
                .contains("\"formatVersion\":2", "\"amount\":\"1000.50\"", "\"bookingToken\":\"marker-token\"");
    }

    @Test
    void anEmptyResultIsStoredToo() throws Exception {
        StoredResult empty = result(HALF_AN_HOUR, List.of());
        store(empty);

        assertThat(results.read(Provider.IGNAV, FINGERPRINT)).contains(empty);
    }

    @Test
    void theEntryEndsWhenTheResultSays() throws Exception {
        store(result(HALF_AN_HOUR, List.of()));
        assertThat(client.redis.getExpire(KEY)).isBetween(1_790L, 1_800L);

        store(result(Duration.ofMillis(100), List.of()));
        Thread.sleep(300);
        assertThat(results.read(Provider.IGNAV, FINGERPRINT)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "short",
                TestData.STORING_ID,
                TestData.STORING_ID + "not json",
                TestData.STORING_ID + "null",
                TestData.STORING_ID + "[]",
                TestData.STORING_ID + "{}",
                "{\"formatVersion\":1,\"passengers\":{\"adults\":1,\"children\":0,\"infants\":0},\"offers\":[]}",
                START + "\"formatVersion\":3,\"passengers\":{\"adults\":1,\"children\":0,\"infants\":0},\"offers\":[]}",
                TestData.STORING_ID
                        + "{\"formatVersion\":2,\"passengers\":{\"adults\":1,\"children\":0,\"infants\":0},\"offers\":[]}",
                START + "\"formatVersion\":2,\"passengers\":null,\"offers\":[]}",
                START + "\"formatVersion\":2,\"passengers\":{\"adults\":0,\"children\":0,\"infants\":0},\"offers\":[]}",
                START
                        + "\"formatVersion\":2,\"passengers\":{\"adults\":1,\"children\":0,\"infants\":0},\"offers\":[null]}",
                START
                        + "\"formatVersion\":2,\"passengers\":{\"adults\":1,\"children\":0,\"infants\":0},\"offers\":[{}]}"
            })
    void anUnreadableEntryOrAnotherVersionCountsAsAbsent(String stored) {
        client.redis.opsForValue().set(KEY, stored, HALF_AN_HOUR);

        assertThat(results.read(Provider.IGNAV, FINGERPRINT)).isEmpty();
    }

    @Test
    void anEntryOfTheEarlierFormatIsNotRead() {
        String earlier = "search:v1:IGNAV:" + FINGERPRINT;
        client.redis
                .opsForValue()
                .set(
                        earlier,
                        "{\"formatVersion\":1,\"passengers\":{\"adults\":1,\"children\":0,\"infants\":0},\"offers\":[]}",
                        HALF_AN_HOUR);
        try {
            assertThat(results.read(Provider.IGNAV, FINGERPRINT)).isEmpty();
        } finally {
            client.redis.delete(earlier);
        }
    }

    /** 200 offers, round trip, 3 stops each way, names of 60 characters and tokens of 2048: the most U3 lets in. */
    @Test
    void theLargestSearchOfTheDesignIsUnderOneMegabyte() throws Exception {
        StoredResult largest = result(
                HALF_AN_HOUR,
                IntStream.range(0, 200)
                        .mapToObj(RedisStoredResultsAdapterTest::largestOffer)
                        .toList());

        assertThat(store(largest)).isTrue();

        assertThat(client.redis.opsForValue().get(KEY)).hasSizeBetween(700_000, RedisStoredResultsAdapter.MAX_BYTES);
        assertThat(results.read(Provider.IGNAV, FINGERPRINT)).contains(largest);
    }

    @Test
    void aResultOverOneMegabyteIsNotStoredSaysSoAndCountsAsAFailedStore() throws Exception {
        ProviderOffer offer = TestData.offer("i".repeat(256), "1000.00", "USD");
        double before = client.failures("store");

        assertThat(store(result(HALF_AN_HOUR, Collections.nCopies(2_500, offer))))
                .isFalse();

        assertThat(client.redis.hasKey(KEY)).isFalse();
        assertThat(client.failures("store")).isEqualTo(before + 1);
    }

    @Test
    void aResultMayHaveOneMegabyteAndNotOneByteMore() throws Exception {
        List<ProviderOffer> offers = new ArrayList<>(IntStream.range(100, 900)
                .mapToObj(number -> TestData.offerWithToken("ign-" + number, "1000", "t".repeat(1_500)))
                .toList());
        while (size(offers) > RedisStoredResultsAdapter.MAX_BYTES - 300) { // room for the last one
            offers.removeLast();
        }
        offers.add(TestData.offerWithToken("ign-last", "1000", "t"));
        int missing = RedisStoredResultsAdapter.MAX_BYTES - size(offers);
        offers.set(offers.size() - 1, TestData.offerWithToken("ign-last", "1000", "t".repeat(1 + missing)));
        assertThat(size(offers)).isEqualTo(RedisStoredResultsAdapter.MAX_BYTES);

        assertThat(store(result(HALF_AN_HOUR, offers))).isTrue();
        assertThat(client.redis.opsForValue().size(KEY)).isEqualTo(RedisStoredResultsAdapter.MAX_BYTES);

        client.redis.delete(KEY);
        offers.set(offers.size() - 1, TestData.offerWithToken("ign-last", "1000", "t".repeat(2 + missing)));
        assertThat(store(result(HALF_AN_HOUR, offers))).isFalse();
        assertThat(client.redis.hasKey(KEY)).isFalse();
    }

    private static int size(List<ProviderOffer> offers) {
        return StoredSearchFormat.write(result(HALF_AN_HOUR, offers), Integer.MAX_VALUE)
                .orElseThrow()
                .length;
    }

    /** Written by the version of phase 1, which may still run when this one starts. */
    @Test
    void anEntryOfPhase1IsStillRead() {
        client.redis
                .opsForValue()
                .set(
                        KEY,
                        START
                                + "\"formatVersion\":2,\"passengers\":{\"adults\":2,\"children\":1,\"infants\":0},"
                                + "\"offers\":[{\"providerOfferId\":\"ign_1\",\"price\":{\"amount\":\"1000.50\","
                                + "\"currency\":\"USD\"},\"bookingType\":\"REDIRECT\",\"bookingLink\":null,"
                                + "\"bookingToken\":\"marker-token\",\"slices\":[{\"origin\":\"BOG\","
                                + "\"destination\":\"MAD\",\"durationMinutes\":645,\"segments\":[{\"carrier\":\"IB\","
                                + "\"carrierName\":\"Iberia\",\"flightNumber\":\"IB6586\",\"origin\":\"BOG\","
                                + "\"destination\":\"MAD\",\"departure\":\"2027-01-21T15:35:00\","
                                + "\"arrival\":\"2027-01-22T08:20:00\",\"aircraft\":null}]}]}]}",
                        HALF_AN_HOUR);

        StoredResult read = results.read(Provider.IGNAV, FINGERPRINT).orElseThrow();

        assertThat(read.storingId()).isEqualTo(TestData.STORING_ID);
        assertThat(read.passengers()).isEqualTo(PASSENGERS);
        assertThat(read.offers()).singleElement().satisfies(offer -> {
            assertThat(offer.price().amountAsString()).isEqualTo("1000.50");
            assertThat(offer.bookingToken().value()).isEqualTo("marker-token");
            assertThat(offer.slices().getFirst().segments().getFirst().flightNumber())
                    .isEqualTo("IB6586");
        });
    }

    @Test
    void twoSitesWithTheSameSearchHaveTheirOwnEntries() throws Exception {
        StoredResult ignav = result(HALF_AN_HOUR, List.of(TestData.offer("same", "1000", "USD")));
        StoredResult serpApi = result(HALF_AN_HOUR, List.of(TestData.offer("same", "980", "USD")));
        String otherKey = "search:v2:SERPAPI:" + FINGERPRINT;
        try {
            store(ignav);
            assertThat(results.read(Provider.SERPAPI, FINGERPRINT)).isEmpty();
            assertThat(results.store(Provider.SERPAPI, FINGERPRINT, serpApi).get(1, TimeUnit.SECONDS))
                    .isTrue();

            assertThat(results.read(Provider.IGNAV, FINGERPRINT)).contains(ignav);
            assertThat(results.read(Provider.SERPAPI, FINGERPRINT)).contains(serpApi);
            assertThat(client.redis.hasKey(otherKey)).isTrue();
        } finally {
            client.redis.delete(otherKey);
        }
    }

    private static ProviderOffer largestOffer(int number) {
        RawSegment segment = new RawSegment(
                "IB", "n".repeat(60), "IB6586", "BOG", "MAD", "2027-01-21T15:35", "2027-01-22T08:20", "a".repeat(60));
        RawSlice slice = new RawSlice("BOG", "MAD", 1_645, Collections.nCopies(4, segment));
        RawOffer raw = new RawOffer(
                "ign_" + "f".repeat(60) + number,
                "123456789012.99",
                "USD",
                "REDIRECT",
                null,
                "t".repeat(2_048),
                List.of(slice, slice));
        return OfferScreening.screen(Provider.IGNAV, List.of(raw), TestData.RATES)
                .usable()
                .getFirst();
    }

    private static StoredResult result(Duration life, List<ProviderOffer> offers) {
        Instant expiresAt = Instant.now().plus(life).truncatedTo(ChronoUnit.MILLIS);
        return new StoredResult(TestData.STORING_ID, expiresAt, PASSENGERS, offers);
    }

    private static boolean store(StoredResult result) throws Exception {
        return results.store(Provider.IGNAV, FINGERPRINT, result).get(1, TimeUnit.SECONDS);
    }
}
