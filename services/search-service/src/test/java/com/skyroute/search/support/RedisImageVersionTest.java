package com.skyroute.search.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import tools.jackson.dataformat.yaml.YAMLMapper;

/** An update of Redis in the Compose file must also reach the tests (cicd-pipeline.md). */
class RedisImageVersionTest {

    private static final Path COMPOSE_FILE = Path.of("..", "..", "infra", "docker-compose", "docker-compose.yml");

    @Test
    void theTestsUseTheRedisImageOfTheComposeFile() throws IOException {
        String composeImage = new YAMLMapper()
                .readTree(Files.readString(COMPOSE_FILE))
                .path("services")
                .path("redis")
                .path("image")
                .asString();

        assertThat(RedisContainers.IMAGE).isEqualTo(composeImage);
    }
}
