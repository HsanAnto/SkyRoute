package com.skyroute.search.adapters.out.telemetry;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.skyroute.search.support.SpanRecorder.tag;
import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.search.support.ServiceTest;
import com.skyroute.search.support.SpanRecorder;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import java.net.URI;
import java.net.http.HttpRequest;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalManagementPort;

/** Metrics, spans and log lines of the running service (BR3.7, BR3.8, NFR11.1 to NFR11.12, NFR15.1, NFR15.2). */
@ExtendWith(OutputCaptureExtension.class)
class TelemetryIntegrationTest extends ServiceTest {

    @LocalManagementPort
    private int managementPort;

    @Autowired
    private SpanRecorder recorder;

    @Autowired
    private SdkTracerProvider tracing;

    @Autowired
    private QuotaGauges gauges;

    @BeforeEach
    void forgetSpans() {
        recorder.clear(tracing);
    }

    @Test
    void theMetricsOfASearchArePublishedWithTheirLabels() {
        adapterAnswers(
                okAnswer().withBody(fixture("/adapter/ignav-two-offers.json").replace("\"1150.50\"", "\"-1\"")));
        search(validSearch());
        search(validSearch());
        gauges.refresh();

        String metrics = prometheus();

        assertThat(metrics)
                .containsPattern("skyroute_provider_search_seconds_bucket\\{provider=\"IGNAV\",le=\"[0-9.]+\"}")
                .contains("skyroute_provider_outcomes_total{provider=\"IGNAV\",status=\"OK\"}")
                .contains("skyroute_cache_reads_total{provider=\"IGNAV\",result=\"hit\"}")
                .contains("skyroute_cache_reads_total{provider=\"IGNAV\",result=\"miss\"}")
                .contains("skyroute_offers_left_out_total{provider=\"IGNAV\",reason=\"price\"}")
                .contains("skyroute_quota_used{limit=\"lifetime\",provider=\"IGNAV\"} 0.0")
                .contains("skyroute_quota_cutoff{limit=\"lifetime\",provider=\"IGNAV\"} 900.0")
                .contains("skyroute_quota_cutoff{limit=\"day\",provider=\"IGNAV\"} 30.0")
                .contains("skyroute_quota_cutoff{limit=\"failed\",provider=\"IGNAV\"} 30.0")
                .contains("skyroute_redis_failures_total{operation=\"reserve\"}")
                .contains("skyroute_provider_retries_total{provider=\"IGNAV\"}")
                .contains("skyroute_offers_not_grouped_total{provider=\"IGNAV\"}")
                .contains("skyroute_circuit_state{provider=\"IGNAV\",state=\"closed\"} 1.0")
                .contains("skyroute_circuit_state{provider=\"IGNAV\",state=\"open\"} 0.0")
                .contains("skyroute_circuit_state{provider=\"IGNAV\",state=\"trial\"} 0.0");
        assertThat(metrics).as("no second timer for the spans").doesNotContain("\nprovider_search", "\nprovider_call");
        assertThat(metrics)
                .as("the other two sites are switched off here")
                .doesNotContain("provider=\"SERPAPI\"", "provider=\"SKYROUTE_AIR\"");
    }

    @Test
    void theAdapterTimerCountsCallsAndNotStoredAnswers() {
        search(validSearch());
        double calls = calls();

        search(validSearch());
        assertThat(calls()).isEqualTo(calls);

        redis.delete(redis.keys("search:*"));
        search(validSearch());
        assertThat(calls()).isEqualTo(calls + 1);
    }

    @Test
    void everySpanOfASearchCarriesTheCorrelationIdAndTheSameTrace() {
        search(validSearch());

        List<SpanData> spans = recorder.spans(tracing);

        assertThat(redisSpans(spans)).as("read, reserve, settle and store").hasSizeGreaterThanOrEqualTo(4);
        assertThat(spans).filteredOn(span -> span.getName().equals("http post")).hasSize(1);
        assertThat(spans).allSatisfy(span -> {
            assertThat(tag(span, "correlation.id")).as(span.getName()).isEqualTo(CORRELATION_ID);
            assertThat(span.getTraceId()).isEqualTo(spans.getFirst().getTraceId());
        });
        assertThat(spans.toString()).doesNotContain("search:v2:", "quota:IGNAV");
    }

    @Test
    void theProviderSpanSaysHowTheProviderAnswered() {
        search(validSearch());
        search(validSearch());
        adapterAnswers(aResponse().withStatus(500));
        search(validSearch(departure().plusDays(1)));

        List<SpanData> spans = recorder.spans(tracing);
        List<SpanData> parts = named(spans, "provider.search");
        List<SpanData> calls = named(spans, "provider.call");

        assertThat(parts)
                .extracting(span -> tag(span, "provider") + " " + tag(span, "status") + " " + tag(span, "from_cache"))
                .containsExactly("IGNAV OK false", "IGNAV OK true", "IGNAV ERROR false");
        assertThat(calls)
                .extracting(span -> tag(span, "provider") + " " + tag(span, "status") + " " + tag(span, "attempt"))
                .containsExactly("IGNAV OK 1", "IGNAV ERROR 1", "IGNAV ERROR 2");
        assertThat(parts)
                .extracting(span -> span.getStatus().getStatusCode() == StatusCode.ERROR)
                .containsExactly(false, false, true);
        assertThat(calls)
                .extracting(span -> span.getStatus().getStatusCode() == StatusCode.ERROR)
                .containsExactly(false, true, true);
        assertThat(calls)
                .extracting(SpanData::getParentSpanId)
                .as("each call inside the part of its site")
                .containsExactly(
                        parts.get(0).getSpanId(),
                        parts.get(2).getSpanId(),
                        parts.get(2).getSpanId());
        assertThat(named(spans, "http post"))
                .extracting(SpanData::getParentSpanId)
                .as("each request inside its call")
                .containsExactlyElementsOf(
                        calls.stream().map(SpanData::getSpanId).toList());
    }

    @Test
    void noOfferIdReachesASpanOrALogLine(CapturedOutput output) {
        String offerId = json(search(validSearch()))
                .path("offers")
                .path(0)
                .path("offerId")
                .asString();
        recorder.clear(tracing);

        get("/api/v1/offers/" + offerId + "?currency=USD&adults=1");
        get("/api/v1/offers/" + offerId + "/more?currency=USD&adults=1");

        List<SpanData> spans = recorder.spans(tracing);
        assertThat(spans).isNotEmpty();
        assertThat(spans.toString()).doesNotContain(offerId).contains("/api/v1/offers/{offerId}");
        assertThat(output.getAll()).doesNotContain(offerId);
    }

    @Test
    void oneLogLineTellsTheOutcomeOfEachSearch(CapturedOutput output) {
        search(validSearch());
        adapterAnswers(aResponse().withStatus(500).withBody("body of the adapter"));
        search(validSearch(departure().plusDays(1)));

        List<String> lines = output.getAll()
                .lines()
                .filter(line -> line.contains("\"message\":\"provider outcome\""))
                .toList();

        assertThat(lines).hasSize(2);
        assertThat(lines.get(0))
                .contains(
                        "\"provider\":\"IGNAV\"",
                        "\"status\":\"OK\"",
                        "\"attempts\":1",
                        "\"received\":2",
                        "\"offers\":2",
                        "\"leftOut\":0",
                        "\"fromCache\":false",
                        "\"latencyMs\":",
                        CORRELATION_ID)
                .doesNotContain("\"reason\"");
        assertThat(lines.get(1))
                .contains(
                        "\"status\":\"ERROR\"",
                        "\"reason\":\"SERVER_ERROR\"",
                        "\"attempts\":2",
                        "\"received\":0",
                        CORRELATION_ID);
        assertThat(output.getAll()).doesNotContain("body of the adapter");
    }

    @Test
    void thePressMetricsArePublishedApartFromThoseOfTheSearches() {
        adapterAnswersLinks(linkFound());
        String offerId = offerId(0);
        double searches = calls();

        press(offerId);
        press(offerId);
        adapterAnswersLinks(aResponse().withStatus(500));
        press(offerId(1));

        String metrics = prometheus();
        assertThat(metrics)
                .contains("skyroute_booking_link_presses_total{provider=\"IGNAV\",result=\"found\"}")
                .contains("skyroute_booking_link_presses_total{provider=\"IGNAV\",result=\"stored\"}")
                .contains("skyroute_booking_link_presses_total{provider=\"IGNAV\",result=\"failed\"}")
                .containsPattern("skyroute_booking_link_duration_seconds_bucket\\{provider=\"IGNAV\",le=\"[0-9.]+\"}")
                .contains("skyroute_redis_failures_total{operation=\"claim\"}")
                .contains("skyroute_redis_failures_total{operation=\"follow\"}")
                .contains("skyroute_redis_failures_total{operation=\"finish\"}");
        assertThat(metrics).as("no second timer for the span").doesNotContain("\nbooking_link");
        assertThat(calls()).as("a link lookup is not a search").isEqualTo(searches);
    }

    @Test
    void everySpanOfAPressCarriesTheCorrelationIdAndTheSameTrace() {
        adapterAnswersLinks(linkFound());
        String offerId = offerId(0);
        recorder.clear(tracing);

        press(offerId);

        List<SpanData> spans = recorder.spans(tracing);
        assertThat(redisSpans(spans))
                .as("read, claim, reserve, settle and finish")
                .hasSize(5);
        assertThat(spans).filteredOn(span -> span.getName().equals("http post")).hasSize(1);
        assertThat(spans).allSatisfy(span -> {
            assertThat(tag(span, "correlation.id")).as(span.getName()).isEqualTo(CORRELATION_ID);
            assertThat(span.getTraceId()).isEqualTo(spans.getFirst().getTraceId());
        });
        assertThat(spans)
                .filteredOn(span -> span.getName().equals("booking.link"))
                .singleElement()
                .satisfies(span -> {
                    assertThat(tag(span, "provider")).isEqualTo("IGNAV");
                    assertThat(tag(span, "result")).isEqualTo("found");
                    assertThat(tag(span, "waited")).isEqualTo("false");
                    assertThat(span.getStatus().getStatusCode()).isNotEqualTo(StatusCode.ERROR);
                });
    }

    @Test
    void oneLogLineTellsTheResultOfEachPress(CapturedOutput output) {
        adapterAnswersLinks(aResponse().withStatus(500).withBody("body of the adapter"));
        press(offerId(0));
        adapterAnswersLinks(linkFound());
        press(offerId(1));

        List<String> lines = output.getAll()
                .lines()
                .filter(line -> line.contains("\"message\":\"booking link\""))
                .toList();

        assertThat(lines).hasSize(2);
        assertThat(lines.get(0)).contains("\"level\":\"WARN\"", "\"result\":\"FAILED\"", CORRELATION_ID);
        assertThat(lines.get(1))
                .contains(
                        "\"provider\":\"IGNAV\"",
                        "\"result\":\"FOUND\"",
                        "\"waited\":false",
                        "\"latencyMs\":",
                        CORRELATION_ID);
        assertThat(output.getAll()).doesNotContain("body of the adapter");
    }

    @Test
    void redisUsedOutsideARequestLeavesNoSpan() {
        gauges.refresh();

        assertThat(recorder.spans(tracing)).isEmpty();
    }

    private static List<SpanData> named(List<SpanData> spans, String name) {
        return spans.stream().filter(span -> span.getName().equals(name)).toList();
    }

    private static List<SpanData> redisSpans(List<SpanData> spans) {
        return spans.stream()
                .filter(span -> "redis".equals(tag(span, "db.system")))
                .toList();
    }

    private double calls() {
        var count = Pattern.compile("skyroute_provider_search_seconds_count\\{provider=\"IGNAV\"} ([0-9.]+)")
                .matcher(prometheus());
        return count.find() ? Double.parseDouble(count.group(1)) : 0;
    }

    private String prometheus() {
        return send(HttpRequest.newBuilder(URI.create("http://localhost:" + managementPort + "/actuator/prometheus")))
                .body();
    }
}
