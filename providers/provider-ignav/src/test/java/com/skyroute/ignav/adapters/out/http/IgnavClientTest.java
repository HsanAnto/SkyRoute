package com.skyroute.ignav.adapters.out.http;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.absent;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.skyroute.ignav.application.IgnavUnavailableException;
import com.skyroute.ignav.application.ProviderSearchQuery;
import com.skyroute.ignav.domain.IgnavFlight;
import java.io.IOException;
import java.io.InputStream;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

/** The Ignav client against WireMock only (never the real API): mapping, key header, errors, 2 s budget. */
class IgnavClientTest {

    private static final String SEARCH_PATH = "/v1/flights/search";
    private static final WireMockServer IGNAV = new WireMockServer(options().dynamicPort());
    private static final ProviderSearchQuery QUERY =
            new ProviderSearchQuery("BOG", "MAD", LocalDate.of(2027, 1, 20), null, 1, 0, 0, "ECONOMY", "USD");

    @BeforeAll
    static void startIgnav() {
        IGNAV.start();
    }

    @AfterAll
    static void stopIgnav() {
        IGNAV.stop();
    }

    @BeforeEach
    void reset() {
        IGNAV.resetAll();
    }

    private static IgnavClient client(String baseUrl, String apiKey) {
        return new IgnavClient(
                RestClient.builder(),
                URI.create(baseUrl),
                SEARCH_PATH,
                "X-Api-Key",
                apiKey,
                Duration.ofSeconds(2),
                Duration.ofSeconds(1));
    }

    @Test
    void readsTheFlightsOfAnAnswerWithoutSendingAKeyWhenNoneIsConfigured() throws IOException {
        IGNAV.stubFor(post(urlEqualTo(SEARCH_PATH)).willReturn(okFixture()));

        List<IgnavFlight> flights = client(IGNAV.baseUrl(), "").search(QUERY);

        assertThat(flights).extracting(IgnavFlight::id).containsExactly("ign-001", "ign-002");
        assertThat(flights.getFirst().price().total()).isEqualTo("1000.00");
        assertThat(flights.getFirst().legs())
                .singleElement()
                .satisfies(leg -> assertThat(leg.flightNumber()).isEqualTo("IB6586"));
        IGNAV.verify(postRequestedFor(urlEqualTo(SEARCH_PATH))
                .withHeader("X-Api-Key", absent())
                .withRequestBody(matchingJsonPath("$.from", equalTo("BOG")))
                .withRequestBody(matchingJsonPath("$.date", equalTo("2027-01-20"))));
    }

    @Test
    void sendsTheKeyHeaderOnlyWhenAKeyIsConfigured() throws IOException {
        IGNAV.stubFor(post(urlEqualTo(SEARCH_PATH)).willReturn(okFixture()));

        client(IGNAV.baseUrl(), "test-key-not-a-secret").search(QUERY);

        IGNAV.verify(
                postRequestedFor(urlEqualTo(SEARCH_PATH)).withHeader("X-Api-Key", equalTo("test-key-not-a-secret")));
    }

    @Test
    void anErrorAnswerMeansIgnavIsUnavailable() {
        IGNAV.stubFor(post(urlEqualTo(SEARCH_PATH)).willReturn(aResponse().withStatus(500)));

        assertThatThrownBy(() -> client(IGNAV.baseUrl(), "").search(QUERY))
                .isInstanceOf(IgnavUnavailableException.class);
    }

    @Test
    void aSlowAnswerTimesOutWithinTheTwoSecondBudget() throws IOException {
        IGNAV.stubFor(post(urlEqualTo(SEARCH_PATH)).willReturn(okFixture().withFixedDelay(2_500)));

        long started = System.nanoTime();
        assertThatThrownBy(() -> client(IGNAV.baseUrl(), "").search(QUERY))
                .isInstanceOf(IgnavUnavailableException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(2_500));
    }

    @Test
    void aRefusedConnectionMeansIgnavIsUnavailable() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }

        assertThatThrownBy(() -> client("http://127.0.0.1:" + closedPort, "").search(QUERY))
                .isInstanceOf(IgnavUnavailableException.class);
    }

    @Test
    void anAnswerWithoutFlightsMeansIgnavIsUnavailable() {
        IGNAV.stubFor(post(urlEqualTo(SEARCH_PATH))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{}")));

        assertThatThrownBy(() -> client(IGNAV.baseUrl(), "").search(QUERY))
                .isInstanceOf(IgnavUnavailableException.class);
    }

    private static com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder okFixture() throws IOException {
        try (InputStream in = IgnavClientTest.class.getResourceAsStream("/ignav/search-two-flights.json")) {
            return aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }
}
