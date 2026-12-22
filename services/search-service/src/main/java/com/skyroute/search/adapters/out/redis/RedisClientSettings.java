package com.skyroute.search.adapters.out.redis;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.ClientOptions.DisconnectedBehavior;
import io.lettuce.core.SocketOptions;
import io.lettuce.core.TimeoutOptions;
import io.lettuce.core.resource.ClientResources;
import io.lettuce.core.resource.Delay;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/** How the Redis client behaves when Redis is slow or gone (NFR2.4, NFR4.4, NFR17.1). */
public final class RedisClientSettings {

    /** Longest time to connect and for one command. */
    public static final Duration TIME_LIMIT = Duration.ofMillis(200);

    static final Duration FIRST_RETRY = Duration.ofMillis(100);
    static final Duration LAST_RETRY = Duration.ofSeconds(2);

    private static final int DELAY_BASE = 2;

    private RedisClientSettings() {}

    /**
     * Commands are refused while disconnected. This also drops the commands that were sent and not answered when the
     * connection broke, so a counter change is never sent twice after a reconnection.
     */
    public static void applyTo(ClientOptions.Builder options) {
        options.disconnectedBehavior(DisconnectedBehavior.REJECT_COMMANDS)
                .socketOptions(
                        SocketOptions.builder().connectTimeout(TIME_LIMIT).build())
                .timeoutOptions(TimeoutOptions.enabled(TIME_LIMIT));
    }

    /** The default delay between attempts grows to 30 s, which is too long to be back within 10 s. */
    public static void applyTo(ClientResources.Builder resources) {
        resources.reconnectDelay(Delay.exponential(FIRST_RETRY, LAST_RETRY, DELAY_BASE, TimeUnit.MILLISECONDS));
    }
}
