package com.skyroute.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.Environment;

/** The time limits of application.yml when no variable changes them. */
class TimeLimitsTest {

    /** What a search and a press need besides their call, for Redis (WholeServiceTest). */
    private static final Duration LONGEST_REST = Duration.ofSeconds(1);

    @Test
    void theLimitsLeaveIgnavTheTimeItNeedsAndAStopWaitsForTheLongestSearch() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.profiles.active=none", "REDIS_HOST=localhost")
                .run(context -> {
                    Environment settings = context.getEnvironment();
                    Duration search = duration(settings, "skyroute.search.ignav.search-timeout");

                    assertThat(search).isEqualTo(Duration.ofMillis(12_300));
                    assertThat(duration(settings, "skyroute.search.ignav.link-timeout"))
                            .isEqualTo(Duration.ofMillis(6_300));
                    assertThat(duration(settings, "spring.lifecycle.timeout-per-shutdown-phase"))
                            .isGreaterThan(search.plus(LONGEST_REST));
                });
    }

    private static Duration duration(Environment settings, String name) {
        return DurationStyle.detectAndParse(settings.getRequiredProperty(name));
    }
}
