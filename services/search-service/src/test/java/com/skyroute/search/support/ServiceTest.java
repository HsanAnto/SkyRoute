package com.skyroute.search.support;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.skyroute.search.contract.OpenApiContract;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The whole service over HTTP, with WireMock as provider-ignav, the only active provider, and a real
 * Redis. */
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

    protected static final String ADAPTER_PATH = "/internal/v1/offers/search";
    protected static final String ADAPTER_LINK_PATH = "/internal/v1/offers/booking-link";
    protected static final String LINK = "https://www.example.com/book?flight=marker-link";
    protected static final String CORRELATION_ID = "7f3c2a10-5b4e-4d2f-9a61-0c8e5d3b2e21";
    protected static final WireMockServer ADAPTER = new WireMockServer(options().dynamicPort());

    private static final HttpClient HTTP =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    static {
        ADAPTER.start();
        Runtime.getRuntime().addShutdownHook(new Thread(ADAPTER::stop));
    }

    @LocalServerPort
    protected int port;

    @Autowired
    protected StringRedisTemplate redis;

    @DynamicPropertySource
    static void addresses(DynamicPropertyRegistry registry) {
        registry.add("skyroute.search.ignav.base-url", ADAPTER::baseUrl);
        // The tests of one class share the service, so failures of one must not open the circuit for the next.
        registry.add("skyroute.search.circuit.calls-observed", () -> 10_000);
        registry.add("spring.data.redis.host", () -> RedisContainers.shared().getHost());
        registry.add("spring.data.redis.port", () -> RedisContainers.shared().getMappedPort(RedisContainers.PORT));
    }

    @BeforeEach
    void startClean() throws InterruptedException {
        ADAPTER.resetAll();
        adapterAnswers(okAnswer());
        awaitRedis();
        redis.delete(redis.keys("search:*"));
        redis.delete("quota:IGNAV");
    }

    protected void awaitRedis() throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            try {
                redis.hasKey("any");
                return;
            } catch (RuntimeException e) {
                Thread.sleep(100);
            }
        }
        throw new IllegalStateException("Redis did not connect");
    }

    protected static void adapterAnswers(ResponseDefinitionBuilder answer) {
        ADAPTER.stubFor(post(urlEqualTo(ADAPTER_PATH)).willReturn(answer));
    }

    protected static ResponseDefinitionBuilder okAnswer() {
        return aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody(fixture("/adapter/ignav-two-offers.json"));
    }

    protected static void adapterAnswersLinks(ResponseDefinitionBuilder answer) {
        ADAPTER.stubFor(post(urlEqualTo(ADAPTER_LINK_PATH)).willReturn(answer));
    }

    protected static ResponseDefinitionBuilder linkAnswer(int status, String body) {
        return aResponse()
                .withStatus(status)
                .withHeader("Content-Type", status < 300 ? "application/json" : "application/problem+json")
                .withBody(body);
    }

    protected static ResponseDefinitionBuilder linkFound() {
        return linkAnswer(200, """
                {"provider":"IGNAV","available":true,"bookingLink":"%s","latencyMs":5,"realCall":false}""".formatted(LINK));
    }

    /** Searches and gives the ID of one offer of the fixture, 0 or 1. */
    protected String offerId(int position) {
        return json(search(validSearch()))
                .path("offers")
                .path(position)
                .path("offerId")
                .asString();
    }

    protected HttpResponse<String> press(String offerId) {
        return send(request("/api/v1/offers/" + offerId + "/booking-link").POST(HttpRequest.BodyPublishers.noBody()));
    }

    protected static LocalDate departure() {
        return LocalDate.now(ZoneOffset.UTC).plusDays(30);
    }

    /** BOG to MAD, 30 days ahead, 1 adult, ECONOMY, USD. */
    protected static String validSearch() {
        return validSearch(departure());
    }

    protected static String validSearch(LocalDate departure) {
        return """
                {"origin":"BOG","destination":"MAD","departureDate":"%s",\
                "passengers":{"adults":1},"cabin":"ECONOMY","currency":"USD"}""".formatted(departure);
    }

    protected HttpResponse<String> search(String body) {
        return send(request("/api/v1/searches")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    protected HttpResponse<String> get(String path) {
        return send(request(path).GET());
    }

    protected HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(15))
                .header("X-Correlation-Id", CORRELATION_ID);
    }

    protected static HttpResponse<String> send(HttpRequest.Builder request) {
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

    /** Checks an error answer: status, type, media type, correlation ID, C1 schema and no internal text. */
    protected static JsonNode assertProblem(HttpResponse<String> response, int status, String type) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(response.headers().firstValue("Content-Type"))
                .hasValueSatisfying(value -> assertThat(value).startsWith("application/problem+json"));
        assertThat(response.headers().firstValue("X-Correlation-Id")).contains(CORRELATION_ID);
        assertThat(OpenApiContract.validate("public-search.yaml", "Problem", response.body()))
                .isEmpty();
        assertThat(response.body()).doesNotContain("Exception", "java.", "skyroute.search", "tools.jackson");
        JsonNode problem = json(response);
        assertThat(problem.path("type").asString()).isEqualTo(type);
        assertThat(problem.path("status").asInt()).isEqualTo(status);
        assertThat(problem.path("correlationId").asString()).isEqualTo(CORRELATION_ID);
        return problem;
    }

    protected static String fixture(String path) {
        try (InputStream in = ServiceTest.class.getResourceAsStream(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
