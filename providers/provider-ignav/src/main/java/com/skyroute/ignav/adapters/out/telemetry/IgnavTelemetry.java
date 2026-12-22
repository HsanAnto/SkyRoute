package com.skyroute.ignav.adapters.out.telemetry;

import com.skyroute.ignav.application.CallResult;
import com.skyroute.ignav.application.IgnavCall;
import com.skyroute.ignav.application.IgnavCallsPort;
import com.skyroute.ignav.application.Operation;
import com.skyroute.ignav.domain.LeftOutReason;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
import org.slf4j.spi.LoggingEventBuilder;

/**
 * Metrics, span and log line of each call to Ignav (NFR11.3, NFR11.6, NFR11.7, NFR11.9, NFR11.10). Every label comes
 * from an enumeration, and nothing here has a token, a link, a key or a text of Ignav (NFR15.1, NFR15.2).
 */
public class IgnavTelemetry implements IgnavCallsPort {

    /** Name of the span around the whole call. */
    public static final String OBSERVATION = "ignav.call";

    static final String CALLS = "skyroute.ignav.calls";
    static final String LEFT_OUT = "skyroute.ignav.left.out";

    private static final String OPERATION = "operation";
    private static final String REAL = "real";
    private static final String RESULT = "result";

    private static final Logger log = LoggerFactory.getLogger(IgnavTelemetry.class);

    private final ObservationRegistry observations;
    private final MeterRegistry meters;

    public IgnavTelemetry(ObservationRegistry observations, MeterRegistry meters) {
        this.observations = observations;
        this.meters = meters;
    }

    /** Marks a span as failed; it has no stack trace, because the result says everything. */
    private static final class FailedCall extends RuntimeException {
        private FailedCall(CallResult result) {
            super(result.name(), null, false, false);
        }
    }

    @Override
    public <T> T measure(Operation operation, Supplier<Measured<T>> call) {
        Observation observation = Observation.createNotStarted(OBSERVATION, observations)
                .contextualName(OBSERVATION)
                .lowCardinalityKeyValue(OPERATION, label(operation));
        return observation.observe(() -> {
            long started = System.nanoTime();
            Measured<T> measured = call.get();
            Duration latency = Duration.ofNanos(System.nanoTime() - started);
            IgnavCall ended = measured.call();
            observation.lowCardinalityKeyValue(REAL, Boolean.toString(ended.realCall()));
            observation.lowCardinalityKeyValue(RESULT, label(ended.result()));
            if (!ended.result().isAnswered()) {
                observation.error(new FailedCall(ended.result()));
            }
            count(ended, latency);
            write(ended, latency);
            return measured.answer();
        });
    }

    private void count(IgnavCall call, Duration latency) {
        Timer.builder(CALLS)
                .description("Time of the calls to Ignav or its stand-in")
                .tag(OPERATION, label(call.operation()))
                .tag(REAL, Boolean.toString(call.realCall()))
                .tag(RESULT, label(call.result()))
                .publishPercentileHistogram()
                .register(meters)
                .record(latency);
        call.leftOut()
                .forEach((reason, itineraries) ->
                        meters.counter(LEFT_OUT, "reason", label(reason)).increment(itineraries));
    }

    private static void write(IgnavCall call, Duration latency) {
        LoggingEventBuilder line = log.atLevel(level(call.result()))
                .addKeyValue(OPERATION, call.operation())
                .addKeyValue(REAL, call.realCall())
                .addKeyValue(RESULT, call.result())
                .addKeyValue("latencyMs", latency.toMillis());
        if (call.operation() == Operation.SEARCH) {
            Map<LeftOutReason, Integer> unusable = new EnumMap<>(LeftOutReason.class);
            unusable.putAll(call.leftOut());
            Integer overLimit = unusable.remove(LeftOutReason.OVER_LIMIT);
            line = line.addKeyValue("offers", call.offers())
                    .addKeyValue("leftOut", unusable.toString())
                    .addKeyValue("overLimit", overLimit == null ? 0 : overLimit);
        } else if (!call.skippedLinks().isEmpty()) {
            line = line.addKeyValue("skippedLinks", call.skippedLinks().toString());
        }
        if (call.code() != null) {
            line = line.addKeyValue("status", call.status()).addKeyValue("ignavCode", label(call.code()));
        }
        line.log(
                call.result() == CallResult.OWNER_NEEDED
                        ? "Ignav refused the call. Check the key, the plan and the limits of the Ignav account"
                        : "Ignav call");
    }

    private static Level level(CallResult result) {
        if (result == CallResult.OWNER_NEEDED) {
            return Level.ERROR;
        }
        return result.isAnswered() ? Level.INFO : Level.WARN;
    }

    private static String label(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
