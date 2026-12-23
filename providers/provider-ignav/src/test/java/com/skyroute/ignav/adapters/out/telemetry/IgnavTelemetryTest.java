package com.skyroute.ignav.adapters.out.telemetry;

import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.ignav.application.CallResult;
import com.skyroute.ignav.application.IgnavCall;
import com.skyroute.ignav.application.IgnavCallsPort.Measured;
import com.skyroute.ignav.application.Operation;
import com.skyroute.ignav.application.TripType;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The response time by trip type, as Prometheus reads it. "Real" is only a label here; nothing is called. */
class IgnavTelemetryTest {

    private final PrometheusMeterRegistry meters = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void theUsualSearchResultsStartAtZeroForTheModeOfTheAdapter(boolean realCalls) {
        telemetry(realCalls);

        for (String trip : new String[] {"one_way", "round_trip"}) {
            for (String result : new String[] {"success", "empty", "timeout"}) {
                assertThat(meters.scrape()).contains(count(realCalls, result, trip) + " 0\n");
            }
        }
        assertThat(meters.scrape()).doesNotContain("real=\"" + !realCalls + "\"", "booking_link");
    }

    @ParameterizedTest
    @CsvSource({"ONE_WAY, one_way, round_trip", "ROUND_TRIP, round_trip, one_way"})
    void aSearchIsCountedInItsOwnTripType(TripType trip, String label, String other) {
        IgnavTelemetry telemetry = telemetry(true);

        telemetry.measure(Operation.SEARCH, () -> new Measured<>("answer", call(trip, CallResult.SUCCESS)));

        assertThat(meters.scrape())
                .contains(count(true, "success", label) + " 1\n", count(true, "success", other) + " 0\n");
    }

    /** A timeout is the slowest answer there is, so leaving it out would make the times look better. */
    @Test
    void aTimeoutIsMeasuredToo() {
        telemetry(true)
                .measure(
                        Operation.SEARCH,
                        () -> new Measured<>("answer", call(TripType.ROUND_TRIP, CallResult.TIMEOUT)));

        assertThat(meters.scrape()).contains(count(true, "timeout", "round_trip") + " 1\n");
    }

    @Test
    void bothTargetsAreBucketsSoThatTheShareWithinThemIsExact() {
        telemetry(true);

        assertThat(meters.scrape()).contains("trip=\"one_way\",le=\"5.0\"}", "trip=\"round_trip\",le=\"10.0\"}");
    }

    private IgnavTelemetry telemetry(boolean realCalls) {
        return new IgnavTelemetry(ObservationRegistry.create(), meters, realCalls);
    }

    private static IgnavCall call(TripType trip, CallResult result) {
        return new IgnavCall(Operation.SEARCH, trip, true, result, 0, Map.of(), Map.of(), null, null);
    }

    private static String count(boolean real, String result, String trip) {
        return "skyroute_ignav_calls_seconds_count{operation=\"search\",real=\"" + real + "\",result=\"" + result
                + "\",trip=\"" + trip + "\"}";
    }
}
