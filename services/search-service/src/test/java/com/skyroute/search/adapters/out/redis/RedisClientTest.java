package com.skyroute.search.adapters.out.redis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.skyroute.search.application.CallResult;
import com.skyroute.search.application.Reservation;
import com.skyroute.search.application.StoreUnavailableException;
import com.skyroute.search.domain.Passengers;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.QuotaPeriods;
import com.skyroute.search.domain.StoredResult;
import com.skyroute.search.domain.TestData;
import com.skyroute.search.support.RedisContainers;
import com.skyroute.search.support.RedisTestClient;
import com.skyroute.search.support.TcpProxy;
import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;

/** What happens when Redis is full, silent, gone or loses the connection (NFR1.1, NFR2.4, NFR4.4, NFR17.1). */
@ExtendWith(OutputCaptureExtension.class)
class RedisClientTest {

    private static final String KEY = "quota:IGNAV";
    private static final QuotaPeriods TODAY = QuotaPeriods.at(Instant.parse("2026-12-22T12:00:00Z"));
    private static final Reservation RESERVATION = new Reservation(Provider.IGNAV, TODAY);
    private static final StoredResult RESULT =
            new StoredResult(new Passengers(1, 0, 0), List.of(TestData.offer("ign-1", "1000.00", "USD")));
    private static final Duration HALF_AN_HOUR = Duration.ofMinutes(30);

    private GenericContainer<?> container;
    private TcpProxy proxy;
    private RedisTestClient client;
    private RedisQuotaAdapter quota;
    private RedisStoredResultsAdapter results;

    @BeforeEach
    void start() {
        container = RedisContainers.create();
        container.start();
        proxy = new TcpProxy(container.getHost(), container.getMappedPort(RedisContainers.PORT));
        client = new RedisTestClient("127.0.0.1", proxy.port()).connected();
        quota = new RedisQuotaAdapter(client.access);
        results = new RedisStoredResultsAdapter(client.access);
    }

    @AfterEach
    void stop() {
        client.close();
        proxy.close();
        container.stop();
    }

    @Test
    void aFullRedisRemovesStoredResultsAndNeverTheCounters() throws Exception {
        client.redis.opsForHash().put(KEY, "lifetime", "417");
        String megabyte = "x".repeat(1_000_000);
        // Filling is preparation, so it does not use the client with the limit of 200 ms.
        RedisClient filler = RedisClient.create(
                "redis://" + container.getHost() + ":" + container.getMappedPort(RedisContainers.PORT));
        try (StatefulRedisConnection<String, String> connection = filler.connect()) {
            for (int i = 0; i < 120; i++) {
                connection.sync().setex("search:v1:IGNAV:" + i, HALF_AN_HOUR.toSeconds(), megabyte);
            }
        } finally {
            filler.shutdown(Duration.ZERO, Duration.ofSeconds(1));
        }

        assertThat(client.redis.keys("search:*")).hasSizeBetween(1, 119);
        assertThat(client.hash(KEY)).containsEntry("lifetime", "417");
        quota.settle(RESERVATION, CallResult.SIMULATED).get(1, TimeUnit.SECONDS);
        assertThat(client.hash(KEY)).containsEntry("lifetime", "416");
    }

    @Test
    void aPausedRedisStopsEveryUseAt200MillisecondsAndIsLoggedOnce(CapturedOutput output) {
        var docker = DockerClientFactory.instance().client();
        docker.pauseContainerCmd(container.getContainerId()).exec();
        try {
            long started = System.nanoTime();
            assertThatThrownBy(() -> results.read(Provider.IGNAV, "f")).isInstanceOf(StoreUnavailableException.class);
            assertThat(millisSince(started)).isBetween(150L, 400L);

            // Settling and storing are sent together, so they share one limit.
            started = System.nanoTime();
            CompletableFuture<Void> settled = quota.settle(RESERVATION, CallResult.FAILED);
            CompletableFuture<Void> stored = results.store(Provider.IGNAV, "f", RESULT, HALF_AN_HOUR);
            assertThatThrownBy(() -> CompletableFuture.allOf(settled, stored).join())
                    .hasCauseInstanceOf(StoreUnavailableException.class);
            assertThat(settled).isCompletedExceptionally();
            assertThat(stored).isCompletedExceptionally();
            assertThat(millisSince(started)).isBetween(150L, 380L);
        } finally {
            docker.unpauseContainerCmd(container.getContainerId()).exec();
        }

        assertThat(client.failures("read")).isEqualTo(1);
        assertThat(client.failures("settle")).isEqualTo(1);
        assertThat(client.failures("store")).isEqualTo(1);
        assertThat(output).containsOnlyOnce("Redis is not answering").contains("reservation not settled");
        // The paused Redis may still run what it had received, so the search read here is another one.
        assertThat(results.read(Provider.IGNAV, "other")).isEmpty();
        assertThat(output).containsOnlyOnce("Redis is answering again");
    }

    @Test
    void aConnectionCutDuringASettleDoesNotRepeatIt() throws Exception {
        client.redis.opsForHash().putAll(KEY, Map.of("lifetime", "10", "month:2026-12", "10", "day:2026-12-22", "10"));
        int connections = proxy.connections();
        proxy.cutAfter("failed:2026-12-22");

        CompletableFuture<Void> settled = quota.settle(RESERVATION, CallResult.FAILED);

        assertThatThrownBy(() -> settled.get(2, TimeUnit.SECONDS)).hasCauseInstanceOf(StoreUnavailableException.class);
        awaitAnswer(Duration.ofSeconds(5));
        Thread.sleep(500);
        assertThat(proxy.connections()).isGreaterThan(connections);
        assertThat(client.hash(KEY))
                .isEqualTo(
                        Map.of("lifetime", "9", "month:2026-12", "9", "day:2026-12-22", "9", "failed:2026-12-22", "1"));
    }

    @Test
    void whileDisconnectedEveryUseFailsAtOnceAndItComesBackWithinTenSeconds() throws Exception {
        proxy.down();
        Thread.sleep(6_000); // long enough for the delay between attempts to reach its maximum

        long started = System.nanoTime();
        assertThatThrownBy(() -> results.read(Provider.IGNAV, "f")).isInstanceOf(StoreUnavailableException.class);
        assertThat(millisSince(started)).isLessThan(100);

        proxy.up();
        awaitAnswer(Duration.ofSeconds(10));
    }

    @Test
    void withoutRedisAtTheStartNoCallerWaitsForTheFirstConnection() throws Exception {
        proxy.down();
        try (RedisTestClient late = new RedisTestClient("127.0.0.1", proxy.port())) {
            RedisStoredResultsAdapter lateResults = new RedisStoredResultsAdapter(late.access);
            long started = System.nanoTime();
            for (int i = 0; i < 10; i++) {
                assertThatThrownBy(() -> lateResults.read(Provider.IGNAV, "f"))
                        .isInstanceOf(StoreUnavailableException.class);
            }
            assertThat(millisSince(started)).isLessThan(200);
            assertThat(late.access.isConnected()).isFalse();

            proxy.up();
            late.connected();
            assertThat(lateResults.read(Provider.IGNAV, "f")).isEmpty();
        }
    }

    /** The connecting thread may run before {@code start} goes on; it must not take that for a stop. */
    @Test
    void connectsAlsoWhenItsThreadRunsBeforeStartReturns() {
        client.access.stop();
        RedisAccess access = client.newAccess();

        access.start(task -> {
            Thread thread = Thread.ofVirtual().start(task);
            try {
                thread.join(Duration.ofSeconds(5));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return thread;
        });

        assertThat(access.isConnected()).isTrue();
        access.stop();
        assertThat(access.isRunning()).isFalse();
    }

    private void awaitAnswer(Duration limit) throws InterruptedException {
        long until = System.nanoTime() + limit.toNanos();
        while (true) {
            try {
                results.read(Provider.IGNAV, "f");
                return;
            } catch (StoreUnavailableException e) {
                assertThat(System.nanoTime()).as("Redis did not come back").isLessThan(until);
                Thread.sleep(50);
            }
        }
    }

    private static long millisSince(long started) {
        return (System.nanoTime() - started) / 1_000_000;
    }
}
