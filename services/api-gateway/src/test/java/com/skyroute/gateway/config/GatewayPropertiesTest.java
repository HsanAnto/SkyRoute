package com.skyroute.gateway.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/** The time limit of the route comes from the environment and is checked at the start. */
class GatewayPropertiesTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(GatewayProperties.class)
    static class Settings {}

    private final ApplicationContextRunner gateway = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(Settings.class)
            .withPropertyValues(
                    "SEARCH_SERVICE_URL=http://localhost:8081",
                    "FRONTEND_ORIGIN=http://localhost:4200",
                    "spring.profiles.active=none");

    @Test
    void theRouteLimitIsLongerThanTheLongestSearchUnlessItIsSet() {
        gateway.run(context ->
                assertThat(context.getEnvironment().getProperty(routeLimit())).isEqualTo("13500"));
        gateway.withPropertyValues("SEARCH_SERVICE_TIMEOUT_MS=6000")
                .run(context -> assertThat(context.getEnvironment().getProperty(routeLimit()))
                        .isEqualTo("6000"));
    }

    @Test
    void aStopWaitsForTheLongestAnswerOfTheRoute() {
        gateway.run(context -> assertThat(DurationStyle.detectAndParse(
                        context.getEnvironment().getRequiredProperty("spring.lifecycle.timeout-per-shutdown-phase")))
                .isGreaterThan(Duration.ofMillis(
                        Long.parseLong(context.getEnvironment().getRequiredProperty(routeLimit())))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "1000", "-5", "soon"})
    void aLimitThatCannotWorkStopsTheStart(String limit) {
        gateway.withPropertyValues("SEARCH_SERVICE_TIMEOUT_MS=" + limit)
                .run(context -> assertThat(context).getFailure().rootCause().hasMessageContaining(limit));
    }

    private static String routeLimit() {
        return "spring.cloud.gateway.server.webflux.routes[0].metadata.response-timeout";
    }
}
