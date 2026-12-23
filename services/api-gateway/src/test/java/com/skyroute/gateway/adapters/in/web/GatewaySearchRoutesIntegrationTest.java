package com.skyroute.gateway.adapters.in.web;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.http.Fault;
import com.skyroute.gateway.contract.OpenApiContract;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The routes of search-service, its connection pool, and what spans and logs never hold: offer IDs and typed text (NFR9.3,
 * NFR15.1, NFR15.2, NFR16.3, C8).
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.tracing.export.otlp.enabled=false")
@ActiveProfiles("test")
@AutoConfigureTracing
@Import(GatewaySearchRoutesIntegrationTest.Recording.class)
@ExtendWith(OutputCaptureExtension.class)
class GatewaySearchRoutesIntegrationTest {

    private static final WireMockServer SEARCH_STUB =
            new WireMockServer(options().dynamicPort().containerThreads(80));
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final String PRESS = "/api/v1/offers/secret-offer-id/booking-link";

    static {
        SEARCH_STUB.start();
    }

    @LocalServerPort
    private int port;

    @Autowired
    private SpanRecorder recorder;

    @Autowired
    private SdkTracerProvider tracing;

    /** Records the spans the gateway exports. */
    @TestConfiguration(proxyBeanMethods = false)
    static class Recording {
        @Bean
        SpanRecorder spanRecorder() {
            return new SpanRecorder();
        }
    }

    static class SpanRecorder implements SpanExporter {

        private final List<SpanData> spans = new CopyOnWriteArrayList<>();

        @Override
        public CompletableResultCode export(Collection<SpanData> batch) {
            spans.addAll(batch);
            return CompletableResultCode.ofSuccess();
        }

        @Override
        public CompletableResultCode flush() {
            return CompletableResultCode.ofSuccess();
        }

        @Override
        public CompletableResultCode shutdown() {
            return CompletableResultCode.ofSuccess();
        }
    }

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
        SEARCH_STUB.stubFor(any(anyUrl()).willReturn(aResponse().withStatus(200).withBody("{}")));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"/api/v1/airports?query=bog", "/api/v1/searches", "/api/v1/offers/abc?currency=USD&adults=1"})
    void routesTheOperationsOfSearchService(String path) throws Exception {
        assertThat(get(path).statusCode()).isEqualTo(200);

        assertThat(SEARCH_STUB.getAllServeEvents())
                .singleElement()
                .satisfies(event -> assertThat(event.getRequest().getUrl()).isEqualTo(path));
    }

    @Test
    void theLongestAnswerOfSearchServicePasses() throws Exception {
        SEARCH_STUB.stubFor(any(anyUrl())
                .willReturn(aResponse().withStatus(200).withFixedDelay(4_900).withBody("{}")));

        assertThat(get("/api/v1/searches").statusCode()).isEqualTo(200);
    }

    @Test
    void aPressIsRoutedAndItsOfferIdReachesNoSpan() throws Exception {
        List<SpanData> spans = spansOf(() -> press().statusCode(), 200);

        assertThat(SEARCH_STUB.getAllServeEvents()).singleElement().satisfies(event -> {
            assertThat(event.getRequest().getUrl()).isEqualTo(PRESS);
            assertThat(event.getRequest().getMethod().getName()).isEqualTo("POST");
        });
        assertThat(spans.toString()).contains("/api/v1/offers/{offerId}");
    }

    @Test
    void theOfferIdOfAPressReachesNoSpanAndNoLogWhenTheRouteFails(CapturedOutput output) throws Exception {
        SEARCH_STUB.stubFor(any(anyUrl()).willReturn(aResponse().withFault(Fault.EMPTY_RESPONSE)));

        spansOf(() -> press().statusCode(), 500);

        assertThat(output).contains("Routing failed with 500").doesNotContain("secret-offer-id");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"/api/v1/bookings", "/api/v1", "/api/v1/searches/1", "/api/v2/airports", "/actuator/health"})
    void anyOtherPathIsNotRouted(String path) throws Exception {
        assertThat(get(path).statusCode()).isEqualTo(404);

        assertThat(SEARCH_STUB.getAllServeEvents()).isEmpty();
    }

    @Test
    void withFiftyConnectionsInUseTheNextRequestGets503AfterHalfASecond() throws Exception {
        SEARCH_STUB.stubFor(any(anyUrl())
                .willReturn(aResponse().withStatus(200).withFixedDelay(2_500).withBody("{}")));
        List<CompletableFuture<HttpResponse<String>>> running = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            running.add(HTTP.sendAsync(request("/api/v1/searches"), BodyHandlers.ofString()));
        }
        Thread.sleep(500); // the 50 requests are on their way; each keeps its connection for 2.5 s

        long started = System.nanoTime();
        HttpResponse<String> refused = get("/api/v1/offers/secret-offer-id?currency=USD&adults=1");
        Duration waited = Duration.ofNanos(System.nanoTime() - started);

        assertThat(refused.statusCode()).isEqualTo(503);
        assertThat(waited).isBetween(Duration.ofMillis(450), Duration.ofMillis(1_200));
        assertThat(refused.body())
                .contains("\"type\":\"/problems/service-unavailable\"")
                .doesNotContain("secret-offer-id");
        assertThat(OpenApiContract.validate("public-search.yaml", "Problem", refused.body()))
                .isEmpty();
        assertThat(running)
                .allSatisfy(request -> assertThat(request.join().statusCode()).isEqualTo(200));
    }

    @Test
    void noOfferIdReachesASpan() throws Exception {
        List<SpanData> spans = spansOf(200);

        assertThat(spans.toString()).contains("/api/v1/offers/{offerId}");
    }

    @Test
    void noOfferIdReachesASpanWhenTheRouteFails() throws Exception {
        SEARCH_STUB.stubFor(any(anyUrl()).willReturn(aResponse().withFixedDelay(5_500)));

        assertThat(spansOf(504))
                .filteredOn(span -> span.getStatus().getStatusCode() == StatusCode.ERROR)
                .isNotEmpty();
    }

    @Test
    void theTypedTextOfAirportsReachesSearchServiceButNoSpan() throws Exception {
        List<SpanData> spans =
                spansOf(() -> get("/api/v1/airports?query=zzmarker").statusCode(), 200);

        assertThat(SEARCH_STUB.getAllServeEvents())
                .singleElement()
                .satisfies(
                        event -> assertThat(event.getRequest().getUrl()).isEqualTo("/api/v1/airports?query=zzmarker"));
        assertThat(spans).allSatisfy(span -> assertThat(span.toString()).contains("/api/v1/airports"));
    }

    @Test
    void theTypedTextOfAirportsReachesNoSpanAndNoLogWhenTheRouteFails(CapturedOutput output) throws Exception {
        SEARCH_STUB.stubFor(any(anyUrl()).willReturn(aResponse().withFault(Fault.EMPTY_RESPONSE)));
        List<String> answers = new CopyOnWriteArrayList<>();

        spansOf(
                () -> {
                    HttpResponse<String> answer = get("/api/v1/airports?query=zzmarker");
                    answers.add(answer.body());
                    return answer.statusCode();
                },
                500);

        assertThat(output)
                .contains("Routing failed with 500", "PrematureCloseException", "stack_trace")
                .doesNotContain("zzmarker");
        assertThat(answers).singleElement().satisfies(body -> {
            assertThat(body).contains("\"instance\":\"/api/v1/airports\"").doesNotContain("zzmarker");
            assertThat(OpenApiContract.validate("public-search.yaml", "Problem", body))
                    .isEmpty();
        });
    }

    @Test
    void noOfferIdReachesTheLogOrTheAnswerWhenSearchServiceDropsTheConnection(CapturedOutput output) throws Exception {
        SEARCH_STUB.stubFor(any(anyUrl()).willReturn(aResponse().withFault(Fault.EMPTY_RESPONSE)));

        HttpResponse<String> answer = get("/api/v1/offers/secret-offer-id?currency=USD&adults=1");

        assertThat(answer.statusCode()).isEqualTo(500);
        assertThat(answer.body())
                .contains("\"correlationId\"")
                .contains("\"instance\":\"/api/v1/offers\"")
                .doesNotContain("secret-offer-id");
        assertThat(OpenApiContract.validate("public-search.yaml", "Problem", answer.body()))
                .isEmpty();
        assertThat(output)
                .contains("Routing failed with 500", "PrematureCloseException", "stack_trace")
                .doesNotContain("secret-offer-id");
    }

    /** The server and client span of one request for offer details. */
    private List<SpanData> spansOf(int expectedStatus) throws Exception {
        return spansOf(
                () -> get("/api/v1/offers/secret-offer-id?currency=USD&adults=1")
                        .statusCode(),
                expectedStatus);
    }

    /** The server and client span of a request, checked for what they never hold and for the correlation ID. */
    private List<SpanData> spansOf(Callable<Integer> request, int expectedStatus) throws Exception {
        tracing.forceFlush().join(5, TimeUnit.SECONDS);
        recorder.spans.clear();

        assertThat(request.call()).isEqualTo(expectedStatus);

        for (int i = 0; i < 50 && recorder.spans.size() < 2; i++) {
            Thread.sleep(50);
            tracing.forceFlush().join(5, TimeUnit.SECONDS);
        }
        List<SpanData> spans = List.copyOf(recorder.spans);
        assertThat(spans).hasSize(2);
        assertThat(spans).allSatisfy(span -> {
            // The text of a recorded exception is in the events, which are part of the text of a span.
            assertThat(span.toString()).doesNotContain("secret-offer-id", "zzmarker");
            assertThat(span.getEvents().toString()).doesNotContain("secret-offer-id", "zzmarker");
            assertThat(span.getAttributes().get(AttributeKey.stringKey("correlation.id")))
                    .isNotNull();
        });
        return spans;
    }

    private HttpResponse<String> press() throws IOException, InterruptedException {
        return HTTP.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + PRESS))
                        .timeout(Duration.ofSeconds(10))
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build(),
                BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return HTTP.send(request(path), BodyHandlers.ofString());
    }

    private HttpRequest request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(10))
                .build();
    }
}
