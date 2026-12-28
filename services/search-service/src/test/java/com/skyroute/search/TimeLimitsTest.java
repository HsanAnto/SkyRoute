package com.skyroute.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.Environment;

/** The time limits of application.yml when no variable changes them. */
class TimeLimitsTest {

    /** What a search and a press need besides their call, for Redis (WholeServiceTest). */
    private static final Duration LONGEST_REST = Duration.ofSeconds(1);

    /** The table "Longest path" of the performance design: 13.1 s for 12.3 s of calls. */
    private static final Duration REST_OF_A_SEARCH = Duration.ofMillis(800);

    private static final List<String> SITES =
            List.of("skyroute.search.ignav", "skyroute.search.serpapi", "skyroute.search.skyroute-air");

    @Test
    void theLimitsLeaveIgnavTheTimeItNeedsAndAStopWaitsForTheLongestSearch() {
        defaults(settings -> {
            Duration search = duration(settings, "skyroute.search.ignav.search-timeout");

            assertThat(search).isEqualTo(Duration.ofMillis(12_300));
            assertThat(duration(settings, "skyroute.search.ignav.link-timeout")).isEqualTo(Duration.ofMillis(6_300));
            assertThat(duration(settings, "spring.lifecycle.timeout-per-shutdown-phase"))
                    .isGreaterThan(search.plus(LONGEST_REST));
        });
    }

    /** Every site ends its part, and the search its rest, before the gateway gives up (NFR1.4, NFR1.5). */
    @Test
    void everySiteEndsBeforeTheGatewayGivesUp() throws IOException {
        Matcher gateway = Pattern.compile("SEARCH_SERVICE_TIMEOUT_MS:([0-9]+)}")
                .matcher(Files.readString(Path.of("../api-gateway/src/main/resources/application.yml")));
        assertThat(gateway.find()).isTrue();
        Duration gatewayLimit = Duration.ofMillis(Long.parseLong(gateway.group(1)));

        defaults(settings -> {
            assertThat(SITES)
                    .allSatisfy(site -> assertThat(
                                    duration(settings, site + ".search-timeout").plus(REST_OF_A_SEARCH))
                            .as(site)
                            .isLessThan(gatewayLimit));
            assertThat(duration(settings, "skyroute.search.serpapi.search-timeout"))
                    .isEqualTo(Duration.ofSeconds(4));
            assertThat(duration(settings, "skyroute.search.skyroute-air.search-timeout"))
                    .isEqualTo(Duration.ofSeconds(4));
        });
    }

    @Test
    void theOtherDefaultsAreThoseOfTheDesign() {
        defaults(settings -> {
            assertThat(settings.getProperty("skyroute.search.ignav.active")).isEqualTo("true");
            assertThat(settings.getProperty("skyroute.search.serpapi.active"))
                    .as("only the local stack switches it on")
                    .isEqualTo("false");
            assertThat(settings.getProperty("skyroute.search.skyroute-air.active"))
                    .isEqualTo("false");
            assertThat(settings.getProperty("skyroute.search.serpapi.monthly-limit"))
                    .isEqualTo("250");
            assertThat(settings.getProperty("skyroute.search.circuit.calls-observed"))
                    .isEqualTo("10");
            assertThat(settings.getProperty("skyroute.search.circuit.failure-percent"))
                    .isEqualTo("50");
            assertThat(duration(settings, "skyroute.search.circuit.open-duration"))
                    .isEqualTo(Duration.ofSeconds(30));
            assertThat(duration(settings, "skyroute.search.retry.window")).isEqualTo(Duration.ofSeconds(2));
            assertThat(duration(settings, "skyroute.search.retry.pause")).isEqualTo(Duration.ofMillis(200));
            assertThat(List.of("price", "duration", "stops"))
                    .extracting(name -> settings.getProperty("skyroute.search.best-weights." + name))
                    .containsExactly("60", "30", "10");
        });
    }

    private static void defaults(Consumer<Environment> check) {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.profiles.active=none", "REDIS_HOST=localhost")
                .run(context -> check.accept(context.getEnvironment()));
    }

    private static Duration duration(Environment settings, String name) {
        return DurationStyle.detectAndParse(settings.getRequiredProperty(name));
    }
}
