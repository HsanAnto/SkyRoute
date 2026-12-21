package com.skyroute.ignav.adapters.in.web;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.skyroute.ignav.contract.OpenApiContract;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * C2 {@code POST /internal/v1/offers/search} with WireMock standing in for Ignav (BR3.5, ADR-002, C2 contract).
 * No test calls the real Ignav API.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ProviderSearchControllerIntegrationTest {

    private static final String IGNAV_PATH = "/v1/flights/search";
    private static final String CORRELATION_ID = "7f3c2a10-5b4e-4d2f-9a61-0c8e5d3b2e21";
    private static final String VALID_SEARCH = """
            {"origin":"BOG","destination":"MAD","departureDate":"2027-01-20",\
            "passengers":{"adults":1},"cabin":"ECONOMY","preferredCurrency":"USD"}""";

    private static final WireMockServer IGNAV = new WireMockServer(options().dynamicPort());

    static {
        IGNAV.start();
    }

    @LocalServerPort
    int port;

    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    @DynamicPropertySource
    static void ignavUrl(DynamicPropertyRegistry registry) {
        registry.add("skyroute.ignav.base-url", IGNAV::baseUrl);
    }

    @AfterAll
    static void stopIgnav() {
        IGNAV.stop();
    }

    @BeforeEach
    void resetIgnav() throws IOException {
        IGNAV.resetAll();
        IGNAV.stubFor(post(urlEqualTo(IGNAV_PATH))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(fixture())));
    }

    @Test
    void answersTheC2ShapeWithStubOffersAndRealCallFalse() throws Exception {
        HttpResponse<String> response = search(VALID_SEARCH);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(OpenApiContract.validate("provider-internal.yaml", "ProviderSearchResult", response.body()))
                .isEmpty();
        assertThat(response.body())
                .contains("\"provider\":\"IGNAV\"")
                .contains("\"realCall\":false")
                .contains("\"providerOfferId\":\"stub_ign-001\"")
                .contains("\"price\":{\"amount\":\"1000.00\",\"currency\":\"USD\"}")
                .contains("\"bookingType\":\"REDIRECT\"");
        assertThat(response.headers().firstValue("X-Correlation-Id")).contains(CORRELATION_ID);
    }

    @Test
    void anIgnavErrorIs502ProviderError() throws Exception {
        IGNAV.stubFor(post(urlEqualTo(IGNAV_PATH)).willReturn(aResponse().withStatus(500)));

        assertProviderError(search(VALID_SEARCH));
    }

    @Test
    void aSlowIgnavIs502ProviderErrorWithinTheTwoSecondBudget() throws Exception {
        IGNAV.stubFor(post(urlEqualTo(IGNAV_PATH))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withFixedDelay(2_500)
                        .withHeader("Content-Type", "application/json")
                        .withBody(fixture())));

        long started = System.nanoTime();
        HttpResponse<String> response = search(VALID_SEARCH);

        assertProviderError(response);
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(2_500));
    }

    @Test
    void anOfferWithoutPriceIs502ProviderError() throws Exception {
        IGNAV.stubFor(post(urlEqualTo(IGNAV_PATH))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"flights\":[{\"id\":\"ign-9\",\"durationMinutes\":1,\"legs\":[{\"airline\":\"IB\","
                                + "\"flightNumber\":\"IB1\",\"from\":\"BOG\",\"to\":\"MAD\","
                                + "\"departure\":\"2027-01-20T10:00\",\"arrival\":\"2027-01-20T20:00\"}]}]}")));

        assertProviderError(search(VALID_SEARCH));
    }

    @Test
    void rejectsAnInvalidRequestWith400() throws Exception {
        HttpResponse<String> response = search("{\"origin\":\"BOG\"}");

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(OpenApiContract.validate("provider-internal.yaml", "Problem", response.body()))
                .isEmpty();
        assertThat(response.body()).contains("\"type\":\"/problems/validation\"");
        assertThat(IGNAV.getAllServeEvents()).isEmpty();
    }

    private static void assertProviderError(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(502);
        assertThat(response.headers().firstValue("Content-Type"))
                .hasValueSatisfying(type -> assertThat(type).startsWith("application/problem+json"));
        assertThat(OpenApiContract.validate("provider-internal.yaml", "Problem", response.body()))
                .isEmpty();
        assertThat(response.body())
                .contains("\"type\":\"/problems/provider-error\"")
                .contains("\"correlationId\":\"" + CORRELATION_ID + "\"");
    }

    private HttpResponse<String> search(String body) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + "/internal/v1/offers/search"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("X-Correlation-Id", CORRELATION_ID)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static String fixture() throws IOException {
        try (InputStream in =
                ProviderSearchControllerIntegrationTest.class.getResourceAsStream("/ignav/search-two-flights.json")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
