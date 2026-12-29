package com.skyroute.gateway.adapters.in.web;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The time of the whole search, for every way an exchange ends, and the internal header, which never leaves the gateway
 * (BR7.3, BR7.4, NFR2.4, NFR4.8, NFR9.5, NFR9.6, NFR11.6).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class SearchTimeIntegrationTest {

    private static final String SEARCHES = "/api/v1/searches";
    private static final String HEADER = "X-Search-Summary";
    private static final String UNKNOWN_NOT_ANSWERED = "unknown unknown false";
    private static final WireMockServer SEARCH_STUB =
            new WireMockServer(options().dynamicPort());
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    static {
        SEARCH_STUB.start();
    }

    @LocalServerPort
    private int port;

    @Autowired
    private MeterRegistry meters;

    private Map<String, Long> before;

    @DynamicPropertySource
    static void searchService(DynamicPropertyRegistry registry) {
        registry.add("skyroute.gateway.search-service-url", SEARCH_STUB::baseUrl);
        registry.add("skyroute.gateway.search-service-timeout-ms", () -> "2000");
    }

    @AfterAll
    static void stopStub() {
        SEARCH_STUB.stop();
    }

    @BeforeEach
    void noteTheCounts() {
        SEARCH_STUB.resetAll();
        before = counts();
    }

    // ---- how the exchange ends

    @ParameterizedTest
    @CsvSource({
        "200, ONE_WAY;LIVE,      one_way live true",
        "200, ONE_WAY;STORED,    one_way stored true",
        "200, ROUND_TRIP;LIVE,   round_trip live true",
        "200, ROUND_TRIP;STORED, round_trip stored true",
        "200, one_way;live,      unknown unknown true",
        "503, ROUND_TRIP;LIVE,   round_trip live false",
        "503, marker-text,       unknown unknown false",
        "500, ONE_WAY;LIVE,      unknown unknown false",
        "502, ONE_WAY;LIVE,      unknown unknown false"
    })
    void anAnswerIsRecordedByItsStatusAndTheHeader(int status, String header, String series, CapturedOutput output)
            throws Exception {
        answers(aResponse().withStatus(status).withHeader(HEADER, header).withBody("{}"));

        HttpResponse<String> response = search();

        assertThat(response.statusCode()).isEqualTo(status);
        assertRecorded(series);
        assertHidden(response);
        assertThat(output.getAll()).doesNotContain("marker-text");
    }

    @ParameterizedTest
    @CsvSource({"200, unknown unknown true", "503, unknown unknown false"})
    void aMissingOrRepeatedHeaderIsUnknownAndTheAnswerPassesUnchanged(int status, String series) throws Exception {
        answers(aResponse().withStatus(status).withBody("{\"a\":1}"));
        assertThat(search().body()).isEqualTo("{\"a\":1}");
        assertRecorded(series);

        before = counts();
        answers(aResponse()
                .withStatus(status)
                .withHeader(HEADER, "ONE_WAY;LIVE", "ONE_WAY;LIVE")
                .withBody("{\"a\":1}"));
        HttpResponse<String> repeated = search();

        assertThat(repeated.body()).isEqualTo("{\"a\":1}");
        assertHidden(repeated);
        assertRecorded(series);
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 413, 429})
    void aRefusedSearchIsNotRecorded(int status) throws Exception {
        answers(aResponse()
                .withStatus(status)
                .withHeader(HEADER, "ONE_WAY;LIVE")
                .withBody("{}"));

        HttpResponse<String> response = search();

        assertThat(response.statusCode()).isEqualTo(status);
        assertHidden(response);
        assertNothingRecorded();
    }

    @Test
    void aSearchThatTakesTooLongIsUnknownWithItsWholeTime() throws Exception {
        answers(aResponse()
                .withStatus(200)
                .withHeader(HEADER, "ONE_WAY;LIVE")
                .withFixedDelay(3_000)
                .withBody("{}"));
        double secondsBefore = seconds(UNKNOWN_NOT_ANSWERED);

        HttpResponse<String> response = search();

        assertThat(response.statusCode()).isEqualTo(504);
        assertHidden(response);
        assertRecorded(UNKNOWN_NOT_ANSWERED);
        assertThat(seconds(UNKNOWN_NOT_ANSWERED) - secondsBefore).isBetween(1.9, 2.9);
    }

    @Test
    void aConnectionThatBreaksIsUnknown() throws Exception {
        answers(aResponse().withFault(Fault.EMPTY_RESPONSE));

        HttpResponse<String> response = search();

        assertThat(response.statusCode()).isEqualTo(500);
        assertHidden(response);
        assertRecorded(UNKNOWN_NOT_ANSWERED);
    }

    @Test
    void anAnswerThatBreaksOffAfterItsHeadersIsUnknown() throws Exception {
        answers(aResponse()
                .withStatus(200)
                .withHeader(HEADER, "ONE_WAY;LIVE")
                .withFault(Fault.MALFORMED_RESPONSE_CHUNK));

        try {
            assertHidden(search());
        } catch (IOException e) {
            // The browser sees a broken answer too.
        }

        assertRecorded(UNKNOWN_NOT_ANSWERED);
    }

    @Test
    void aBrowserThatLeavesBeforeTheAnswerIsUnknownWithTheTimeUntilItLeft() throws Exception {
        answers(aResponse()
                .withStatus(200)
                .withHeader(HEADER, "ONE_WAY;LIVE")
                .withFixedDelay(1_800)
                .withBody("{}"));
        double secondsBefore = seconds(UNKNOWN_NOT_ANSWERED);

        try (Socket browser = new Socket("localhost", port)) {
            browser.getOutputStream()
                    .write(("POST " + SEARCHES + " HTTP/1.1\r\nHost: localhost\r\nContent-Type: application/json\r\n"
                                    + "Content-Length: 2\r\n\r\n{}")
                            .getBytes(StandardCharsets.US_ASCII));
            Thread.sleep(700);
        }

        assertRecorded(UNKNOWN_NOT_ANSWERED);
        assertThat(seconds(UNKNOWN_NOT_ANSWERED) - secondsBefore).isBetween(0.5, 1.5);
        Thread.sleep(1_500); // the answer of search-service has come meanwhile
        assertRecorded(UNKNOWN_NOT_ANSWERED);
    }

    @Test
    void onlySearchesAreMeasured() throws Exception {
        answers(aResponse().withStatus(200).withHeader(HEADER, "ONE_WAY;LIVE").withBody("{}"));

        assertThat(get("/api/v1/airports?query=bog").statusCode()).isEqualTo(200);
        assertThat(get(SEARCHES).statusCode()).isEqualTo(200);
        assertThat(post("/api/v1/offers/abc/booking-link").statusCode()).isEqualTo(200);
        assertNothingRecorded();

        assertThat(post("/api/v1/%73earches").statusCode()).isEqualTo(200);
        assertRecorded("one_way live true");
    }

    // ---- the header

    @ParameterizedTest
    @ValueSource(ints = {200, 204, 302, 400, 404, 410, 413, 500, 502, 503, 504})
    void theHeaderIsOnNoAnswerOfAnyRoute(int status) throws Exception {
        answers(aResponse()
                .withStatus(status)
                .withHeader(HEADER, "ONE_WAY;LIVE")
                .withHeader("x-search-summary", "ROUND_TRIP;LIVE"));

        for (HttpResponse<String> response : List.of(
                post(SEARCHES),
                get("/api/v1/airports?query=bog"),
                get("/api/v1/offers/abc?currency=USD&adults=1"),
                post("/api/v1/offers/abc/booking-link"))) {
            assertThat(response.statusCode()).isEqualTo(status);
            assertHidden(response);
        }
    }

    /** The gateway writes these itself: a route that does not exist, a time limit and a broken connection. */
    @Test
    void theHeaderIsOnNoAnswerThatTheGatewayWritesItself() throws Exception {
        HttpResponse<String> noRoute = post("/api/v1/unknown");
        assertThat(noRoute.statusCode()).isEqualTo(404);
        assertHidden(noRoute);

        answers(aResponse().withStatus(200).withHeader(HEADER, "ONE_WAY;LIVE").withFixedDelay(2_500));
        HttpResponse<String> late = get("/api/v1/airports?query=bog");
        assertThat(late.statusCode()).isEqualTo(504);
        assertHidden(late);

        answers(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER));
        HttpResponse<String> broken = get("/api/v1/offers/abc?currency=USD&adults=1");
        assertThat(broken.statusCode()).isEqualTo(500);
        assertHidden(broken);
    }

    @Test
    void aHeaderSentByTheBrowserIsNeitherPassedOnNorMeasured() throws Exception {
        answers(aResponse().withStatus(200).withBody("{}"));

        HttpResponse<String> response = HTTP.send(
                request(SEARCHES)
                        .header(HEADER, "ONE_WAY;STORED")
                        .POST(BodyPublishers.ofString("{}"))
                        .build(),
                BodyHandlers.ofString());

        assertHidden(response);
        assertThat(SEARCH_STUB.getAllServeEvents())
                .singleElement()
                .satisfies(event ->
                        assertThat(event.getRequest().containsHeader(HEADER)).isFalse());
        assertRecorded("unknown unknown true");
    }

    // ---- the body

    @Test
    void theFirstPartOfAnAnswerPassesBeforeTheLastOneHasCome() throws Exception {
        String body = "a".repeat(100_000);
        answers(aResponse()
                .withStatus(200)
                .withHeader(HEADER, "ONE_WAY;LIVE")
                .withBody(body)
                .withChunkedDribbleDelay(2, 1_500));

        long started = System.nanoTime();
        HttpResponse<InputStream> response =
                HTTP.send(request(SEARCHES).POST(BodyPublishers.ofString("{}")).build(), BodyHandlers.ofInputStream());
        try (InputStream answer = response.body()) {
            assertThat(answer.read()).isEqualTo('a');
            Duration firstPart = Duration.ofNanos(System.nanoTime() - started);
            assertThat(answer.readAllBytes()).hasSize(body.length() - 1);
            Duration whole = Duration.ofNanos(System.nanoTime() - started);

            assertThat(whole.minus(firstPart)).isGreaterThan(Duration.ofMillis(500));
        }
        assertRecorded("one_way live true");
    }

    // ---- helpers

    private static void answers(ResponseDefinitionBuilder answer) {
        SEARCH_STUB.stubFor(any(anyUrl()).willReturn(answer));
    }

    private HttpResponse<String> search() throws IOException, InterruptedException {
        return post(SEARCHES);
    }

    private HttpResponse<String> post(String path) throws IOException, InterruptedException {
        return HTTP.send(request(path).POST(BodyPublishers.ofString("{}")).build(), BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return HTTP.send(request(path).GET().build(), BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(10));
    }

    private static void assertHidden(HttpResponse<?> response) {
        assertThat(response.headers().map())
                .as("the internal header, also in another case")
                .doesNotContainKeys(HEADER, "x-search-summary");
        assertThat(response.headers().firstValue(HEADER)).isEmpty();
        assertThat(response.headers().firstValue("X-Correlation-Id")).isPresent();
    }

    /** Exactly one more than before in this series and in no other one. The record is written after the answer. */
    private void assertRecorded(String series) throws InterruptedException {
        for (int i = 0; i < 40 && counts().equals(before); i++) {
            Thread.sleep(50);
        }
        Map<String, Long> expected = new TreeMap<>(before);
        expected.merge(series, 1L, Long::sum);
        assertThat(counts()).isEqualTo(expected);
    }

    private void assertNothingRecorded() throws InterruptedException {
        Thread.sleep(300);
        assertThat(counts()).isEqualTo(before);
    }

    private Map<String, Long> counts() {
        Map<String, Long> counts = new TreeMap<>();
        for (Timer timer : meters.get("skyroute.search.time").timers()) {
            counts.put(series(timer), timer.count());
        }
        return counts;
    }

    private double seconds(String series) {
        return meters.get("skyroute.search.time").timers().stream()
                .filter(timer -> series(timer).equals(series))
                .findFirst()
                .orElseThrow()
                .totalTime(TimeUnit.SECONDS);
    }

    private static String series(Timer timer) {
        return timer.getId().getTag("trip_type") + " " + timer.getId().getTag("source") + " "
                + timer.getId().getTag("answered");
    }
}
