package com.skyroute.search.support;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * The Redis container of the tests, started once and shared by every test class; Testcontainers removes it when the
 * JVM ends. It runs with the memory policy of the Compose file. Tests that stop, pause or fill Redis start their own
 * with {@link #create()}.
 */
public final class RedisContainers {

    /** Must equal the image of the Compose file; {@code RedisImageVersionTest} compares them. */
    public static final String IMAGE = "redis:8.12.2-alpine";

    public static final int PORT = 6379;

    private static final GenericContainer<?> SHARED = create();

    private RedisContainers() {}

    public static synchronized GenericContainer<?> shared() {
        if (!SHARED.isRunning()) {
            SHARED.start();
        }
        return SHARED;
    }

    @SuppressWarnings("resource")
    public static GenericContainer<?> create() {
        return new GenericContainer<>(DockerImageName.parse(IMAGE))
                .withExposedPorts(PORT)
                .withCommand(
                        "redis-server",
                        "--appendonly",
                        "yes",
                        "--save",
                        "",
                        "--maxmemory",
                        "80mb",
                        "--maxmemory-policy",
                        "volatile-ttl");
    }
}
