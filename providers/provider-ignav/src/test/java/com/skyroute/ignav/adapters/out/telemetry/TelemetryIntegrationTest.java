package com.skyroute.ignav.adapters.out.telemetry;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.skyroute.ignav.support.SpanRecorder.tag;
import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.ignav.adapters.out.http.IgnavJson;
import com.skyroute.ignav.support.ServiceTest;
import com.skyroute.ignav.support.SpanRecorder;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import java.util.List;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** Metrics, spans and log lines of the running adapter (NFR11.1 to NFR11.3, NFR11.6 to NFR11.10, NFR15.1). */
@ExtendWith(OutputCaptureExtension.class)
class TelemetryIntegrationTest extends ServiceTest {

    @Autowired
    private SpanRecorder recorder;

    @Autowired
    private SdkTracerProvider tracing;

    @BeforeEach
    void forgetSpans() {
        recorder.clear(tracing);
    }

    @Test
    void bothMetricsArePublishedWithTheirLabels() {
        searchAnswers(okJson(IgnavJson.fares(IgnavJson.itinerary("t1", "10"), IgnavJson.itinerary("t2", "0"))));
        search(VALID_SEARCH);
        linkAnswers(aResponse().withStatus(429));
        link(VALID_LINK);

        String metrics = management("/actuator/prometheus").body();

        assertThat(metrics)
                .contains(
                        "skyroute_ignav_calls_seconds_count{operation=\"search\",real=\"false\",result=\"success\",trip=\"one_way\"}",
                        "skyroute_ignav_calls_seconds_count{operation=\"booking_link\",real=\"false\",result=\"owner_needed\",trip=\"one_way\"}",
                        "skyroute_ignav_left_out_total{reason=\"price\"}")
                .containsPattern("skyroute_ignav_calls_seconds_bucket\\{operation=\"search\".*le=\"[0-9.]+\"}");
        assertThat(metrics).as("no second timer for the span").doesNotContain("\nignav_call");
        assertThat(metrics).doesNotContain("marker-");
    }

    @Test
    void eachCallHasOneSpanInTheTraceOfItsRequest() {
        search(VALID_SEARCH);
        linkAnswers(aResponse().withStatus(500));
        link(VALID_LINK);
        linkAnswers(aResponse().withStatus(404).withBody(IgnavJson.error("ignav_id_not_found")));
        link(VALID_LINK);

        List<SpanData> spans = recorder.spans(tracing);
        List<SpanData> calls = spans.stream()
                .filter(span -> span.getName().equals("ignav.call"))
                .toList();

        assertThat(calls)
                .extracting(
                        span -> tag(span, "operation"),
                        span -> tag(span, "trip"),
                        span -> tag(span, "real"),
                        span -> tag(span, "result"),
                        span -> span.getStatus().getStatusCode() == StatusCode.ERROR)
                .containsExactly(
                        Tuple.tuple("search", "one_way", "false", "success", false),
                        Tuple.tuple("booking_link", "one_way", "false", "refused", true),
                        Tuple.tuple("booking_link", "one_way", "false", "gone", false));
        assertThat(spans)
                .hasSize(6)
                .allSatisfy(span -> assertThat(tag(span, "correlation.id")).isEqualTo(CORRELATION_ID));
        assertThat(calls)
                .allSatisfy(call -> assertThat(spans)
                        .anySatisfy(
                                request -> assertThat(call.getParentSpanId()).isEqualTo(request.getSpanId())));
        assertThat(spans.toString()).doesNotContain("marker-", "example.com", "/api/fares");
    }

    @Test
    void ignavReceivesNoneOfOurHeaders() {
        search(VALID_SEARCH);

        assertThat(IGNAV.getAllServeEvents())
                .singleElement()
                .satisfies(event -> assertThat(event.getRequest().getAllHeaderKeys())
                        .extracting(String::toLowerCase)
                        .doesNotContain("x-correlation-id", "traceparent", "baggage", "x-api-key"));
    }

    @ParameterizedTest
    @CsvSource({
        "200, any,                 INFO,  SUCCESS",
        "404, ignav_id_not_found,  INFO,  GONE",
        "404, itinerary_not_found, INFO,  EMPTY",
        "401, marker-code,         ERROR, OWNER_NEEDED",
        "503, marker-code,         WARN,  REFUSED"
    })
    void eachCallWritesOneLineAtTheLevelOfItsResult(
            int status, String code, String level, String result, CapturedOutput output) {
        if (status != 200) {
            linkAnswers(aResponse().withStatus(status).withBody(IgnavJson.error(code)));
        }

        link(VALID_LINK);

        List<String> lines = callLines(output);
        assertThat(lines)
                .singleElement()
                .satisfies(line -> assertThat(line)
                        .contains(
                                "\"" + level + "\"",
                                "\"operation\":\"BOOKING_LINK\"",
                                "\"trip\":\"ONE_WAY\"",
                                "\"real\":false",
                                "\"result\":\"" + result + "\"",
                                "\"latencyMs\":",
                                CORRELATION_ID)
                        .doesNotContain("\"offers\""));
        if (status == 401) {
            assertThat(lines.getFirst()).contains("Check the key", "\"status\":401", "\"ignavCode\":\"unknown\"");
        }
        assertThat(output).as("no token, link, message or code of Ignav").doesNotContain("marker-", "example.com");
    }

    @Test
    void theLineOfASearchCountsWhatWasLeftOut(CapturedOutput output) {
        searchAnswers(okJson(IgnavJson.fares(
                IgnavJson.itinerary("t1", "10"), IgnavJson.itinerary("t2", "0"), IgnavJson.itinerary("t3", "12"))));

        search(VALID_SEARCH);

        assertThat(callLines(output))
                .singleElement()
                .satisfies(line -> assertThat(line)
                        .contains("\"offers\":1", "\"leftOut\":\"{PRICE=1, REPEATED=1}\"", "\"overLimit\":0"));
    }

    private static List<String> callLines(CapturedOutput output) {
        return output.getAll()
                .lines()
                .filter(line -> line.contains("\"operation\""))
                .toList();
    }
}
