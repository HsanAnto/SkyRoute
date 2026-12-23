package com.skyroute.ignav;

import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.skyroute.ignav.adapters.out.http.IgnavJson;
import com.skyroute.ignav.config.IgnavProperties;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * The adapter as a process: what it refuses to start with, what it says at start, and how it stops (WF3, NFR11.5,
 * NFR13.2 to NFR13.4). No test starts it with real calls on; {@code IgnavConfigurationTest} covers that mode.
 */
@ExtendWith(OutputCaptureExtension.class)
class StartUpTest {

    private static final String STAND_IN = "IGNAV_BASE_URL=http://localhost:1";

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "local | IGNAV_REAL_API=true  | IGNAV_API_KEY=                 | IGNAV_API_KEY is missing",
                "local | IGNAV_REAL_API=true  | IGNAV_API_KEY=marker key       | IGNAV_API_KEY is not a valid key",
                "local | IGNAV_REAL_API=false | IGNAV_BASE_URL=https://ignav.com | IGNAV_BASE_URL points at Ignav",
                "local | IGNAV_REAL_API=TRUE  | IGNAV_BASE_URL=https://API.ignav.com. | IGNAV_BASE_URL points at Ignav",
                "local | IGNAV_REAL_API=false | IGNAV_BASE_URL=marker text     | IGNAV_BASE_URL is not a web address",
                "test  | skyroute.ignav.real-api=true | IGNAV_API_KEY=marker-key | IGNAV_REAL_API is true in the test",
                "local | IGNAV_SEARCH_TIMEOUT_MS=1000 | IGNAV_REAL_API=false   | IGNAV_SEARCH_TIMEOUT_MS is not longer",
                "local | IGNAV_LINK_TIMEOUT_MS=900    | IGNAV_REAL_API=false   | IGNAV_LINK_TIMEOUT_MS is not longer",
                "local | IGNAV_SEARCH_TIMEOUT_MS=soon | IGNAV_REAL_API=false   | skyroute.ignav.search-timeout",
                "local | IGNAV_INCLUDE_AGENCIES=maybe | IGNAV_REAL_API=false   | skyroute.ignav.include-agencies"
            })
    void anUnsafeOrIncompleteSettingStopsTheStartAndIsNamed(
            String profile, String first, String second, String named, CapturedOutput output) {
        assertThatThrownBy(() -> start(profile, STAND_IN, first, second));

        assertThat(output)
                .contains("APPLICATION FAILED TO START")
                .contains(named)
                .doesNotContain("\tat java.base")
                .doesNotContain("marker key", "marker-key", "marker text");
    }

    @Test
    void theStandInIsTheDefaultAndSaysSo(CapturedOutput output) {
        start("local").close();

        assertThat(output).contains("Ignav calls go to the stand-in").doesNotContain("Real Ignav calls are ON");
    }

    @Test
    void theTimeLimitsHaveTheirDefaultsAndTheSettingsHideTheKey() {
        try (ConfigurableApplicationContext service = start("local", "IGNAV_API_KEY=marker-key")) {
            IgnavProperties properties = service.getBean(IgnavProperties.class);

            assertThat(properties.searchTimeout()).isEqualTo(Duration.ofSeconds(12));
            assertThat(properties.linkTimeout()).isEqualTo(Duration.ofSeconds(6));
            assertThat(properties.connectTimeout()).isEqualTo(Duration.ofSeconds(1));
            assertThat(properties.includeAgencies()).isFalse();
            assertThat(service.getEnvironment()
                            .getProperty("spring.lifecycle.timeout-per-shutdown-phase", Duration.class))
                    .as("a stop waits for the longest call")
                    .isGreaterThan(properties.searchTimeout());
            assertThat(properties.toString()).contains("[hidden]").doesNotContain("marker-key");
        }
    }

    @Test
    void theRemovedSettingsHaveNoEffect() throws Exception {
        WireMockServer standIn = standIn(0);
        try (ConfigurableApplicationContext service = start(
                "local",
                "IGNAV_BASE_URL=" + standIn.baseUrl(),
                "IGNAV_SEARCH_PATH=/elsewhere",
                "IGNAV_API_KEY_HEADER=X-Other",
                "IGNAV_API_KEY=marker-key")) {
            assertThat(search(service).get().statusCode()).isEqualTo(200);

            assertThat(standIn.getAllServeEvents()).singleElement().satisfies(event -> {
                assertThat(event.getRequest().getUrl()).isEqualTo("/api/fares/one-way");
                assertThat(event.getRequest().getHeaders().toString()).doesNotContain("marker-key");
            });
        } finally {
            standIn.stop();
        }
    }

    @Test
    void healthDoesNotDependOnIgnavAndSendsItNothing() throws Exception {
        WireMockServer standIn = standIn(0);
        try (ConfigurableApplicationContext service = start("local", "IGNAV_BASE_URL=" + standIn.baseUrl())) {
            assertThat(health(service)).contains("\"UP\"");
            assertThat(standIn.getAllServeEvents()).isEmpty();
            standIn.stop();

            assertThat(health(service)).contains("\"UP\"");
        }
    }

    @Test
    void aStopWaitsForTheRunningCall() throws Exception {
        WireMockServer standIn = standIn(1_500);
        try {
            ConfigurableApplicationContext service = start("local", "IGNAV_BASE_URL=" + standIn.baseUrl());
            CompletableFuture<HttpResponse<String>> running = search(service);
            Thread.sleep(500);

            service.close();

            assertThat(running.get().statusCode()).isEqualTo(200);
            assertThat(standIn.getAllServeEvents()).hasSize(1);
        } finally {
            standIn.stop();
        }
    }

    private static WireMockServer standIn(int delay) {
        WireMockServer standIn = new WireMockServer(options().dynamicPort());
        standIn.start();
        standIn.stubFor(any(anyUrl())
                .willReturn(
                        okJson(IgnavJson.fares(IgnavJson.itinerary("t1", "1"))).withFixedDelay(delay)));
        return standIn;
    }

    private static CompletableFuture<HttpResponse<String>> search(ConfigurableApplicationContext service) {
        String body = """
                {"origin":"BOG","destination":"MAD","departureDate":"2027-01-20",\
                "passengers":{"adults":1},"cabin":"ECONOMY"}""";
        return HttpClient.newHttpClient()
                .sendAsync(
                        HttpRequest.newBuilder(address(service, "local.server.port", "/internal/v1/offers/search"))
                                .header("Content-Type", "application/json")
                                .POST(HttpRequest.BodyPublishers.ofString(body))
                                .build(),
                        BodyHandlers.ofString());
    }

    private static String health(ConfigurableApplicationContext service) throws Exception {
        URI address = address(service, "local.management.port", "/actuator/health");
        return HttpClient.newHttpClient()
                .send(HttpRequest.newBuilder(address).build(), BodyHandlers.ofString())
                .body();
    }

    private static URI address(ConfigurableApplicationContext service, String port, String path) {
        return URI.create("http://localhost:" + service.getEnvironment().getProperty(port) + path);
    }

    private static ConfigurableApplicationContext start(String profile, String... settings) {
        List<String> arguments = new ArrayList<>(List.of(
                "--spring.profiles.active=" + profile,
                "--server.port=0",
                "--management.server.port=0",
                "--management.opentelemetry.tracing.export.otlp.endpoint=http://localhost:1/v1/traces"));
        for (String setting : settings) {
            arguments.removeIf(argument -> argument.startsWith("--" + setting.substring(0, setting.indexOf('=') + 1)));
            arguments.add("--" + setting.strip());
        }
        return SpringApplication.run(ProviderIgnavApplication.class, arguments.toArray(String[]::new));
    }
}
