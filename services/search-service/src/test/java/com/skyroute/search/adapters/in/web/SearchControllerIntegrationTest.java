package com.skyroute.search.adapters.in.web;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.skyroute.search.contract.OpenApiContract;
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
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * {@code POST /api/v1/searches} end to end inside the service, with WireMock standing in for provider-ignav
 * (BR3.3, BR3.4, BR2.3, NFR16.2, C1 contract).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@AutoConfigureTracing
class SearchControllerIntegrationTest {

    private static final String ADAPTER_PATH = "/internal/v1/offers/search";
    private static final String CORRELATION_ID = "7f3c2a10-5b4e-4d2f-9a61-0c8e5d3b2e21";
    private static final String VALID_SEARCH = """
            {"origin":"BOG","destination":"MAD","departureDate":"2027-01-20",\
            "passengers":{"adults":1},"cabin":"ECONOMY","currency":"USD"}""";

    private static final WireMockServer ADAPTER = new WireMockServer(options().dynamicPort());

    static {
        ADAPTER.start();
    }

    @LocalServerPort
    int port;

    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    @DynamicPropertySource
    static void adapterUrl(DynamicPropertyRegistry registry) {
        registry.add("skyroute.search.ignav.base-url", ADAPTER::baseUrl);
    }

    @AfterAll
    static void stopAdapter() {
        ADAPTER.stop();
    }

    @BeforeEach
    void resetAdapter() throws IOException {
        ADAPTER.resetAll();
        ADAPTER.stubFor(post(urlEqualTo(ADAPTER_PATH))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(fixture("/adapter/ignav-two-offers.json"))));
    }

    @Test
    void answersAValidSearchWithTheAdapterOffersInTheC1Shape() throws Exception {
        HttpResponse<String> response = search(VALID_SEARCH);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type"))
                .hasValueSatisfying(type -> assertThat(type).startsWith("application/json"));
        assertThat(OpenApiContract.validate("public-search.yaml", "SearchResult", response.body()))
                .isEmpty();
        assertThat(response.body())
                .contains("\"status\":\"COMPLETE\"")
                .contains("\"provider\":\"IGNAV\",\"status\":\"OK\",\"offers\":2")
                .contains("\"offerId\":\"stub_ign-001\"")
                .contains("\"price\":{\"amount\":\"1000.00\",\"currency\":\"USD\"}")
                .contains("\"itineraryKey\":\"IB6586@2027-01-20T15:35\"");
    }

    @Test
    void forwardsTheCorrelationIdAndTraceContextToTheAdapterAndEchoesIt() throws Exception {
        HttpResponse<String> response = search(VALID_SEARCH);

        assertThat(response.headers().firstValue("X-Correlation-Id")).contains(CORRELATION_ID);
        ADAPTER.verify(postRequestedFor(urlEqualTo(ADAPTER_PATH))
                .withHeader("X-Correlation-Id", equalTo(CORRELATION_ID))
                .withHeader("traceparent", matching("^00-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}$"))
                .withRequestBody(matchingJsonPath("$.origin", equalTo("BOG")))
                .withRequestBody(matchingJsonPath("$.passengers.adults", equalTo("1")))
                .withRequestBody(matchingJsonPath("$.preferredCurrency", equalTo("USD"))));
    }

    @Test
    void rejectsAnInvalidRequestWith400ValidationProblem() throws Exception {
        HttpResponse<String> response = search("""
                {"origin":"bogota","destination":"MAD","departureDate":"2027-01-20",\
                "passengers":{"adults":0},"cabin":"ECONOMY","currency":"GBP"}""");

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.headers().firstValue("Content-Type"))
                .hasValueSatisfying(type -> assertThat(type).startsWith("application/problem+json"));
        assertThat(OpenApiContract.validate("public-search.yaml", "Problem", response.body()))
                .isEmpty();
        assertThat(response.body())
                .contains("\"type\":\"/problems/validation\"")
                .contains("\"field\":\"origin\"")
                .contains("\"field\":\"passengers.adults\"")
                .contains("\"field\":\"currency\"")
                .contains("\"correlationId\":\"" + CORRELATION_ID + "\"");
        assertThat(ADAPTER.getAllServeEvents()).isEmpty();
    }

    @Test
    void rejectsAMalformedBodyWith400() throws Exception {
        HttpResponse<String> response = search("{not json");

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("\"type\":\"/problems/validation\"");
    }

    @Test
    void answers503NoProviderAvailableWhenTheAdapterAnswers502() throws Exception {
        ADAPTER.stubFor(
                post(urlEqualTo(ADAPTER_PATH))
                        .willReturn(
                                aResponse()
                                        .withStatus(502)
                                        .withHeader("Content-Type", "application/problem+json")
                                        .withBody(
                                                "{\"type\":\"/problems/provider-error\",\"title\":\"Provider error\",\"status\":502}")));

        HttpResponse<String> response = search(VALID_SEARCH);

        assertNoProviderAvailable(response);
    }

    @Test
    void answers503WithinTheBudgetWhenTheAdapterIsSlowerThan3Seconds() throws Exception {
        ADAPTER.stubFor(post(urlEqualTo(ADAPTER_PATH))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withFixedDelay(3_500)
                        .withHeader("Content-Type", "application/json")
                        .withBody(fixture("/adapter/ignav-two-offers.json"))));

        long started = System.nanoTime();
        HttpResponse<String> response = search(VALID_SEARCH);
        Duration elapsed = Duration.ofNanos(System.nanoTime() - started);

        assertNoProviderAvailable(response);
        assertThat(elapsed).isBetween(Duration.ofMillis(2_900), Duration.ofMillis(3_500));
    }

    @Test
    void answers503WhenTheAdapterAnswersMalformedData() throws Exception {
        ADAPTER.stubFor(
                post(urlEqualTo(ADAPTER_PATH))
                        .willReturn(
                                aResponse()
                                        .withStatus(200)
                                        .withHeader("Content-Type", "application/json")
                                        .withBody(
                                                "{\"provider\":\"IGNAV\",\"realCall\":false,\"offers\":[{\"providerOfferId\":\"x\"}]}")));

        assertNoProviderAvailable(search(VALID_SEARCH));
    }

    private void assertNoProviderAvailable(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(response.headers().firstValue("X-Correlation-Id")).contains(CORRELATION_ID);
        assertThat(OpenApiContract.validate("public-search.yaml", "Problem", response.body()))
                .isEmpty();
        assertThat(response.body())
                .contains("\"type\":\"/problems/no-provider-available\"")
                .contains("\"status\":503")
                .contains("\"correlationId\":\"" + CORRELATION_ID + "\"");
    }

    private HttpResponse<String> search(String body) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/searches"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("X-Correlation-Id", CORRELATION_ID)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static String fixture(String path) throws IOException {
        try (InputStream in = SearchControllerIntegrationTest.class.getResourceAsStream(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
