package com.skyroute.gateway.adapters.in.web;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import com.skyroute.gateway.contract.OpenApiContract;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * Gateway routing, correlation filter, CORS and error answers, with WireMock standing in for search-service
 * (BR2.2, BR2.3, BR3.5, NFR9.4 to NFR9.8, NFR11.2, NFR13.6, AC1.3.3, AC1.3.5).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@AutoConfigureTracing
class GatewayRoutingIntegrationTest {

    private static final String FRONTEND_ORIGIN = "http://localhost:4200";
    private static final String SEARCHES = "/api/v1/searches";
    private static final String LOWERCASE_ID = "7f3c2a10-5b4e-4d2f-9a61-0c8e5d3b2e21";
    private static final String UPPERCASE_ID = "7F3C2A10-5B4E-4D2F-9A61-0C8E5D3B2E21";
    private static final String UUID_PATTERN = "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$";
    private static final String SEARCH_BODY = """
            {"origin":"BOG","destination":"MAD","departureDate":"2027-01-20",\
            "passengers":{"adults":1},"cabin":"ECONOMY","currency":"USD"}""";

    private static final WireMockServer SEARCH_STUB =
            new WireMockServer(options().dynamicPort());

    static {
        SEARCH_STUB.start();
    }

    @LocalServerPort
    int port;

    WebTestClient client;

    @DynamicPropertySource
    static void searchServiceUrl(DynamicPropertyRegistry registry) {
        registry.add("skyroute.gateway.search-service-url", SEARCH_STUB::baseUrl);
        // Shorter than the default, so that the tests of the limit are short; GatewayPropertiesTest checks the default.
        registry.add("skyroute.gateway.search-service-timeout-ms", () -> "5000");
    }

    @AfterAll
    static void stopStub() {
        SEARCH_STUB.stop();
    }

    @BeforeEach
    void setUp() {
        SEARCH_STUB.resetAll();
        SEARCH_STUB.stubFor(post(urlEqualTo(SEARCHES))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"searchId\":\"s-1\",\"status\":\"COMPLETE\",\"providers\":[],\"offers\":[]}")));
        client = WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + port)
                .responseTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Test
    void createsACorrelationIdWhenMissingForwardsItAndEchoesIt() {
        String echoed = postSearch(null)
                .expectStatus()
                .isOk()
                .returnResult(String.class)
                .getResponseHeaders()
                .getFirst("X-Correlation-Id");

        assertThat(echoed).matches(UUID_PATTERN);
        SEARCH_STUB.verify(postRequestedFor(urlEqualTo(SEARCHES)).withHeader("X-Correlation-Id", equalTo(echoed)));
    }

    @Test
    void keepsAValidLowercaseCorrelationId() {
        postSearch(LOWERCASE_ID).expectStatus().isOk().expectHeader().valueEquals("X-Correlation-Id", LOWERCASE_ID);

        SEARCH_STUB.verify(
                postRequestedFor(urlEqualTo(SEARCHES)).withHeader("X-Correlation-Id", equalTo(LOWERCASE_ID)));
    }

    @Test
    void normalizesAnUppercaseCorrelationIdToLowercase() {
        postSearch(UPPERCASE_ID).expectStatus().isOk().expectHeader().valueEquals("X-Correlation-Id", LOWERCASE_ID);

        SEARCH_STUB.verify(
                postRequestedFor(urlEqualTo(SEARCHES)).withHeader("X-Correlation-Id", equalTo(LOWERCASE_ID)));
    }

    @Test
    void replacesAMalformedCorrelationIdAndNeverForwardsIt() {
        String echoed = postSearch("not-a-uuid")
                .expectStatus()
                .isOk()
                .returnResult(String.class)
                .getResponseHeaders()
                .getFirst("X-Correlation-Id");

        assertThat(echoed).matches(UUID_PATTERN);
        List<LoggedRequest> received = SEARCH_STUB.findAll(postRequestedFor(urlEqualTo(SEARCHES)));
        assertThat(received).hasSize(1);
        assertThat(received.getFirst()
                        .getHeaders()
                        .getHeader("X-Correlation-Id")
                        .values())
                .containsExactly(echoed);
    }

    @Test
    void echoesTheCorrelationIdOnADownstreamProblemAnswer() {
        SEARCH_STUB.stubFor(post(urlEqualTo(SEARCHES))
                .willReturn(aResponse()
                        .withStatus(503)
                        .withHeader("Content-Type", "application/problem+json")
                        .withBody("{\"type\":\"/problems/no-provider-available\",\"title\":\"No provider\","
                                + "\"status\":503,\"correlationId\":\"" + LOWERCASE_ID + "\"}")));

        postSearch(UPPERCASE_ID)
                .expectStatus()
                .isEqualTo(503)
                .expectHeader()
                .valueEquals("X-Correlation-Id", LOWERCASE_ID);
    }

    @Test
    void answersAPreflightFromTheFrontendOrigin() {
        client.options()
                .uri(SEARCHES)
                .header(HttpHeaders.ORIGIN, FRONTEND_ORIGIN)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "content-type,x-correlation-id,traceparent")
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONTEND_ORIGIN)
                .expectHeader()
                .value(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS,
                        methods -> assertThat(methods).contains("POST"))
                .expectHeader()
                .valueEquals(HttpHeaders.ACCESS_CONTROL_MAX_AGE, "600")
                .expectHeader()
                .doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS);
    }

    @Test
    void refusesAPreflightFromAnotherOrigin() {
        client.options()
                .uri(SEARCHES)
                .header(HttpHeaders.ORIGIN, "http://evil.example")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .exchange()
                .expectStatus()
                .isForbidden()
                .expectHeader()
                .doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN);

        assertThat(SEARCH_STUB.getAllServeEvents()).isEmpty();
    }

    @Test
    void exposesTheCorrelationIdHeaderToTheFrontend() {
        client.post()
                .uri(SEARCHES)
                .header(HttpHeaders.ORIGIN, FRONTEND_ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(SEARCH_BODY)
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONTEND_ORIGIN)
                .expectHeader()
                .value(
                        HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
                        exposed -> assertThat(exposed).containsIgnoringCase("X-Correlation-Id"));
    }

    @Test
    void hasNoRouteToInternalEndpoints() {
        client.post()
                .uri("/internal/v1/offers/search")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange()
                .expectStatus()
                .isNotFound();

        assertThat(SEARCH_STUB.getAllServeEvents()).isEmpty();
    }

    @Test
    void answers504UpstreamTimeoutWhenSearchServiceIsSlowerThanItsLimit() {
        SEARCH_STUB.stubFor(post(urlEqualTo(SEARCHES))
                .willReturn(aResponse().withStatus(200).withFixedDelay(5_500).withBody("{}")));

        long started = System.nanoTime();
        EntityExchangeResult<String> result = client.post()
                .uri(SEARCHES)
                .header(HttpHeaders.ORIGIN, FRONTEND_ORIGIN)
                .header("X-Correlation-Id", LOWERCASE_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(SEARCH_BODY)
                .exchange()
                .expectStatus()
                .isEqualTo(504)
                .expectHeader()
                .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectHeader()
                .valueEquals("X-Correlation-Id", LOWERCASE_ID)
                .expectHeader()
                .valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONTEND_ORIGIN)
                .expectBody(String.class)
                .returnResult();
        Duration elapsed = Duration.ofNanos(System.nanoTime() - started);

        assertThat(elapsed).isBetween(Duration.ofMillis(4_900), Duration.ofMillis(5_500));
        assertThat(result.getResponseBody())
                .contains("\"type\":\"/problems/upstream-timeout\"")
                .contains("\"status\":504")
                .contains("\"correlationId\":\"" + LOWERCASE_ID + "\"");
        assertThat(OpenApiContract.validate("public-search.yaml", "Problem", result.getResponseBody()))
                .isEmpty();
    }

    @Test
    void startsANewTraceWhenTraceparentIsInvalidAndStillSucceeds() {
        String invalid = "00-zzzz-not-a-trace-01";

        client.post()
                .uri(SEARCHES)
                .header("traceparent", invalid)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(SEARCH_BODY)
                .exchange()
                .expectStatus()
                .isOk();

        SEARCH_STUB.verify(postRequestedFor(urlEqualTo(SEARCHES))
                .withHeader("traceparent", matching("^00-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}$")));
    }

    @Test
    void removesAUserIdSentByTheBrowser() {
        client.post()
                .uri(SEARCHES)
                .header("X-User-Id", "someone-else")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(SEARCH_BODY)
                .exchange()
                .expectStatus()
                .isOk();

        List<LoggedRequest> received = SEARCH_STUB.findAll(postRequestedFor(anyUrl()));
        assertThat(received)
                .singleElement()
                .satisfies(request ->
                        assertThat(request.containsHeader("X-User-Id")).isFalse());
    }

    private WebTestClient.ResponseSpec postSearch(String correlationId) {
        WebTestClient.RequestBodySpec request = client.post().uri(SEARCHES).contentType(MediaType.APPLICATION_JSON);
        if (correlationId != null) {
            request.header("X-Correlation-Id", correlationId);
        }
        return request.bodyValue(SEARCH_BODY).exchange();
    }
}
