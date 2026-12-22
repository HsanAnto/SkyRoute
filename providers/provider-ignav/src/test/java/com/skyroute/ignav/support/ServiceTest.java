package com.skyroute.ignav.support;

import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.skyroute.ignav.adapters.out.http.IgnavJson;
import com.skyroute.ignav.contract.OpenApiContract;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The whole adapter over HTTP, with WireMock as the stand-in for Ignav. No test calls the real one. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@AutoConfigureTracing
@AutoConfigureMetrics
@Import(ServiceTest.Recording.class)
public abstract class ServiceTest {

    /** Records the spans besides exporting them. */
    @TestConfiguration(proxyBeanMethods = false)
    static class Recording {
        @Bean
        SpanRecorder spanRecorder() {
            return new SpanRecorder();
        }
    }

    protected static final String CORRELATION_ID = "7f3c2a10-5b4e-4d2f-9a61-0c8e5d3b2e21";
    protected static final String VALID_SEARCH = """
            {"origin":"BOG","destination":"MAD","departureDate":"2027-01-20",\
            "passengers":{"adults":1},"cabin":"ECONOMY","preferredCurrency":"USD"}""";
    protected static final String VALID_LINK = "{\"bookingToken\":\"marker-token\",\"slices\":1}";
    protected static final WireMockServer IGNAV = new WireMockServer(options().dynamicPort());

    private static final HttpClient HTTP =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    static {
        IGNAV.start();
        Runtime.getRuntime().addShutdownHook(new Thread(IGNAV::stop));
    }

    @LocalServerPort
    protected int port;

    @LocalManagementPort
    protected int managementPort;

    @DynamicPropertySource
    static void address(DynamicPropertyRegistry registry) {
        registry.add("skyroute.ignav.base-url", IGNAV::baseUrl);
    }

    @BeforeEach
    void startClean() {
        IGNAV.resetAll();
        searchAnswers(okJson(IgnavJson.fares(IgnavJson.itinerary("marker-token", "1000"))));
        linkAnswers(okJson(IgnavJson.links(IgnavJson.purchase(
                List.of("outbound"),
                IgnavJson.link("airline", "exact_flight", "1000", "www.example.com/marker-link")))));
    }

    protected static void searchAnswers(ResponseDefinitionBuilder answer) {
        IGNAV.stubFor(post(urlEqualTo("/api/fares/one-way")).willReturn(answer));
        IGNAV.stubFor(post(urlEqualTo("/api/fares/round-trip")).willReturn(answer));
    }

    protected static void linkAnswers(ResponseDefinitionBuilder answer) {
        IGNAV.stubFor(post(urlEqualTo("/api/fares/booking-links")).willReturn(answer));
    }

    protected HttpResponse<String> search(String body) {
        return call("/internal/v1/offers/search", body);
    }

    protected HttpResponse<String> link(String body) {
        return call("/internal/v1/offers/booking-link", body);
    }

    private HttpResponse<String> call(String path, String body) {
        return send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("X-Correlation-Id", CORRELATION_ID)
                .POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    protected HttpResponse<String> management(String path) {
        return send(HttpRequest.newBuilder(URI.create("http://localhost:" + managementPort + path)));
    }

    private static HttpResponse<String> send(HttpRequest.Builder request) {
        try {
            return HTTP.send(request.build(), BodyHandlers.ofString());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    protected static JsonNode json(HttpResponse<String> response) {
        return new JsonMapper().readTree(response.body());
    }

    /** Checks an answer with content against C2. */
    protected static JsonNode assertAnswer(HttpResponse<String> response, String schema) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(response.headers().firstValue("X-Correlation-Id")).contains(CORRELATION_ID);
        assertThat(OpenApiContract.validate("provider-internal.yaml", schema, response.body()))
                .isEmpty();
        return json(response);
    }

    /** Checks an error answer: status, type, media type, correlation ID, C2 schema and no internal text. */
    protected static JsonNode assertProblem(HttpResponse<String> response, int status, String type) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(response.headers().firstValue("Content-Type"))
                .hasValueSatisfying(value -> assertThat(value).startsWith("application/problem+json"));
        assertThat(response.headers().firstValue("X-Correlation-Id")).contains(CORRELATION_ID);
        assertThat(OpenApiContract.validate("provider-internal.yaml", "Problem", response.body()))
                .isEmpty();
        assertThat(response.body()).doesNotContain("Exception", "java.", "skyroute.ignav", "tools.jackson", "marker-");
        JsonNode problem = json(response);
        assertThat(problem.path("type").asString()).isEqualTo(type);
        assertThat(problem.path("correlationId").asString()).isEqualTo(CORRELATION_ID);
        return problem;
    }
}
