package com.skyroute.gateway.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig;
import io.micrometer.core.instrument.distribution.pause.PauseDetector;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

/** The metric of the whole search and what happens when it cannot be written (NFR4.8, NFR11.6). */
@ExtendWith(OutputCaptureExtension.class)
class SearchTimeWebFilterTest {

    @Test
    void hasTheFixedLimitsAndOnlyLabelsFromTheTwoEnumerations() {
        PrometheusMeterRegistry meters = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);

        new SearchTimeWebFilter(meters);

        List<String> limits = Pattern.compile(
                        "skyroute_search_time_seconds_bucket\\{answered=\"true\",source=\"live\",trip_type=\"one_way\",le=\"([^\"]+)\"}")
                .matcher(meters.scrape())
                .results()
                .map(line -> line.group(1))
                .toList();
        assertThat(limits)
                .containsExactly(
                        "0.1", "0.2", "0.3", "0.5", "1.0", "2.0", "3.0", "4.0", "5.0", "6.0", "7.0", "8.0", "9.0",
                        "10.0", "11.0", "12.0", "13.5", "+Inf");
        assertThat(meters.getMeters().stream().map(Meter::getId))
                .hasSize(10)
                .extracting(id -> id.getTag("trip_type") + " " + id.getTag("source"))
                .containsOnly(
                        "one_way live", "one_way stored", "round_trip live", "round_trip stored", "unknown unknown");
    }

    @Test
    void anErrorWhileRecordingIsOneWarningAndChangesNoAnswer(CapturedOutput output) {
        SearchTimeWebFilter filter = new SearchTimeWebFilter(new BrokenRegistry());
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/api/v1/searches"));

        StepVerifier.create(filter.filter(exchange, passed -> {
                    passed.getResponse().setStatusCode(HttpStatus.OK);
                    return passed.getResponse().setComplete();
                }))
                .verifyComplete();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(output.getAll()).containsOnlyOnce("A search could not be measured");
    }

    @Test
    void aRequestThatTheGatewayRefusesIsNoSearchAndItsErrorPasses() {
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        ResponseStatusException refusal = new ResponseStatusException(HttpStatus.METHOD_NOT_ALLOWED);

        StepVerifier.create(new SearchTimeWebFilter(meters)
                        .filter(
                                MockServerWebExchange.from(MockServerHttpRequest.post("/api/v1/searches")),
                                passed -> Mono.error(refusal)))
                .verifyErrorSatisfies(error -> assertThat(error).isSameAs(refusal));

        assertThat(meters.get(SearchTimeWebFilter.METRIC).timers())
                .allSatisfy(timer -> assertThat(timer.count()).isZero());
    }

    /** Its timers cannot record. */
    private static final class BrokenRegistry extends SimpleMeterRegistry {
        @Override
        protected Timer newTimer(Meter.Id id, DistributionStatisticConfig config, PauseDetector pauses) {
            Timer timer = Mockito.mock(Timer.class);
            Mockito.when(timer.getId()).thenReturn(id);
            Mockito.doThrow(new IllegalStateException("the registry is broken"))
                    .when(timer)
                    .record(Mockito.any(Duration.class));
            return timer;
        }
    }
}
