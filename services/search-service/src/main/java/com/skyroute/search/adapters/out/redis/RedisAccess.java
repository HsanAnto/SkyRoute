package com.skyroute.search.adapters.out.redis;

import com.skyroute.search.application.StoreUnavailableException;
import io.lettuce.core.RedisCommandExecutionException;
import io.lettuce.core.RedisException;
import io.lettuce.core.RedisLoadingException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * The only way to Redis. Every use ends within 200 ms, a failure becomes a {@link StoreUnavailableException} and is
 * counted, and Redis going down and coming back is logged once each (NFR2.4, NFR11.6, NFR11.12).
 *
 * <p>The first connection is made by one background thread and never by a request: with several requests at once, each
 * would wait for the attempts of the others. After that, Lettuce reconnects by itself.
 */
public class RedisAccess implements SmartLifecycle {

    /** What Redis is used for; also the {@code operation} label of the metric. */
    public enum Operation {
        READ,
        RESERVE,
        SETTLE,
        STORE,
        CLAIM,
        FOLLOW,
        FINISH
    }

    static final String FAILURES = "skyroute.redis.failures";

    private static final Logger log = LoggerFactory.getLogger(RedisAccess.class);

    private final RedisConnectionFactory connections;
    private final StringRedisTemplate template;
    private final Executor executor;
    private final Map<Operation, Counter> failureCounters = new EnumMap<>(Operation.class);

    private final AtomicBoolean up = new AtomicBoolean(true);
    private volatile boolean connected;
    private volatile boolean running;
    private volatile Thread connector;

    /** @param executor runs the uses of Redis nobody waits for one by one; it must carry the log context along */
    public RedisAccess(RedisConnectionFactory connections, Executor executor, MeterRegistry meters) {
        this.connections = connections;
        this.template = new StringRedisTemplate(connections);
        this.executor = executor;
        for (Operation operation : Operation.values()) {
            failureCounters.put(
                    operation,
                    Counter.builder(FAILURES)
                            .description("Uses of Redis that failed or took over 200 ms")
                            .tag("operation", operation.name().toLowerCase(Locale.ROOT))
                            .register(meters));
        }
    }

    @Override
    public void start() {
        start(Thread.ofVirtual().name("redis-connector")::start);
    }

    /** @param starter runs the task on a new thread; it may already have ended when the thread is returned */
    void start(Function<Runnable, Thread> starter) {
        // Set before the thread exists: the thread stops trying as soon as it reads false.
        running = true;
        connector = starter.apply(this::connect);
    }

    @Override
    public void stop() {
        running = false;
        Thread thread = connector;
        if (thread != null) {
            thread.interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    public boolean isConnected() {
        return connected;
    }

    /** Uses Redis now. */
    <T> T use(Operation operation, RedisCallback<T> callback) {
        if (!connected) {
            throw failed(operation, new RedisException("not connected yet"));
        }
        T answer;
        try {
            answer = template.execute(callback);
        } catch (DataAccessException | RedisException e) {
            throw failed(operation, e);
        }
        markUp();
        return answer;
    }

    /** Uses Redis on another thread, so that two uses can run at the same time. */
    CompletableFuture<Void> start(Operation operation, RedisCallback<?> callback) {
        return CompletableFuture.runAsync(() -> use(operation, callback), executor);
    }

    /** Counts a store that was not even sent, for example because the value is too large. */
    void countFailure(Operation operation) {
        failureCounters.get(operation).increment();
    }

    private StoreUnavailableException failed(Operation operation, RuntimeException cause) {
        countFailure(operation);
        if (isRefusal(cause)) {
            // Redis answered: it is up, but it did not accept the command, for example because its memory is full.
            log.warn("Redis refused a command ({})", operation);
        } else {
            markDown();
        }
        return new StoreUnavailableException("Redis failed: " + operation, cause);
    }

    private static boolean isRefusal(Throwable cause) {
        for (Throwable current = cause; current != null; current = current.getCause()) {
            if (current instanceof RedisCommandExecutionException) {
                return !(current instanceof RedisLoadingException);
            }
        }
        return false;
    }

    private void markDown() {
        if (up.compareAndSet(true, false)) {
            log.warn("Redis is not answering; searches and offer details are unavailable until it is back");
        }
    }

    private void markUp() {
        if (up.compareAndSet(false, true)) {
            log.info("Redis is answering again");
        }
    }

    private void connect() {
        Duration delay = RedisClientSettings.FIRST_RETRY;
        while (running && !connected && !Thread.currentThread().isInterrupted()) {
            try (RedisConnection connection = connections.getConnection()) {
                connection.ping();
                connected = true;
                markUp();
            } catch (RuntimeException e) {
                markDown();
                delay = pause(delay);
            }
        }
    }

    private Duration pause(Duration delay) {
        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        Duration next = delay.multipliedBy(2);
        return next.compareTo(RedisClientSettings.LAST_RETRY) > 0 ? RedisClientSettings.LAST_RETRY : next;
    }
}
