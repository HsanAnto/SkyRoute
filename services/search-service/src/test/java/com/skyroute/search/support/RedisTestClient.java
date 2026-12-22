package com.skyroute.search.support;

import com.skyroute.search.adapters.out.redis.RedisAccess;
import com.skyroute.search.adapters.out.redis.RedisClientSettings;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.resource.ClientResources;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;

/** What one instance of the service uses to reach Redis, with the client settings of production and no Spring. */
public final class RedisTestClient implements AutoCloseable {

    private final ClientResources resources;
    private final LettuceConnectionFactory factory;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    public final RedisAccess access;
    /** For preparing and reading data in the tests. */
    public final StringRedisTemplate redis;

    public RedisTestClient(GenericContainer<?> container) {
        this(container.getHost(), container.getMappedPort(RedisContainers.PORT));
    }

    public RedisTestClient(String host, int port) {
        ClientOptions.Builder options = ClientOptions.builder();
        RedisClientSettings.applyTo(options);
        ClientResources.Builder clientResources = ClientResources.builder();
        RedisClientSettings.applyTo(clientResources);
        resources = clientResources.build();
        LettuceClientConfiguration client = LettuceClientConfiguration.builder()
                .commandTimeout(RedisClientSettings.TIME_LIMIT)
                .clientOptions(options.build())
                .clientResources(resources)
                .build();
        factory = new LettuceConnectionFactory(new RedisStandaloneConfiguration(host, port), client);
        factory.afterPropertiesSet();
        factory.start();
        redis = new StringRedisTemplate(factory);
        access = new RedisAccess(factory, executor, meters);
        access.start();
    }

    /** Another way to the same Redis, not started yet. */
    public RedisAccess newAccess() {
        return new RedisAccess(factory, executor, new SimpleMeterRegistry());
    }

    /** Waits until the first connection is made in the background. */
    public RedisTestClient connected() {
        long limit = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!access.isConnected()) {
            if (System.nanoTime() > limit) {
                throw new IllegalStateException("Redis did not connect");
            }
            Thread.onSpinWait();
        }
        return this;
    }

    public Map<String, String> hash(String key) {
        Map<String, String> fields = new TreeMap<>();
        redis.<String, String>opsForHash().entries(key).forEach(fields::put);
        return fields;
    }

    public double failures(String operation) {
        return meters.get("skyroute.redis.failures")
                .tag("operation", operation)
                .counter()
                .count();
    }

    @Override
    public void close() {
        access.stop();
        executor.close();
        factory.destroy();
        resources.shutdown(0, 1, TimeUnit.SECONDS);
    }
}
