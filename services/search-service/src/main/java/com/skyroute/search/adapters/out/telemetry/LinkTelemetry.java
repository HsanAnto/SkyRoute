package com.skyroute.search.adapters.out.telemetry;

import com.skyroute.search.application.LinkMetricsPort;
import com.skyroute.search.domain.PressOutcome;
import com.skyroute.search.domain.PressOutcome.Measured;
import com.skyroute.search.domain.Provider;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;

/**
 * Metrics, span and log line of a press, apart from those of the searches (BR5.9, NFR11.4, NFR11.8, NFR11.11,
 * NFR11.12). Every label comes from an enumeration. Nothing here knows the link, the token or the offer ID.
 */
public class LinkTelemetry implements LinkMetricsPort {

    /** Name of the span around a press. */
    public static final String OBSERVATION = "booking.link";

    static final String PRESSES = "skyroute.booking.link.presses";
    static final String TIMES = "skyroute.booking.link.duration";

    private static final String PROVIDER = "provider";
    private static final String RESULT = "result";
    private static final String WAITED = "waited";

    /** The results that are an answer about the offer and not a failure. */
    private static final Set<Measured> GOOD = Set.of(Measured.STORED, Measured.FOUND, Measured.NONE, Measured.GONE);

    private static final Logger log = LoggerFactory.getLogger(LinkTelemetry.class);

    private final ObservationRegistry observations;
    private final MeterRegistry meters;

    public LinkTelemetry(ObservationRegistry observations, MeterRegistry meters) {
        this.observations = observations;
        this.meters = meters;
    }

    /** Marks a span as failed; it has no stack trace, because the result says everything. */
    private static final class PressFailure extends RuntimeException {
        private PressFailure(Measured result) {
            super(result.name(), null, false, false);
        }
    }

    @Override
    public Press measure(Provider provider, Supplier<Press> press) {
        Observation observation = Observation.createNotStarted(OBSERVATION, observations)
                .contextualName(OBSERVATION)
                .lowCardinalityKeyValue(PROVIDER, provider.name());
        return observation.observe(() -> {
            long started = System.nanoTime();
            // Stays like this only when the press ends with an error nobody expected.
            Press ended = new Press(PressOutcome.FAILED, null, false);
            try {
                ended = press.get();
                return ended;
            } finally {
                record(observation, provider, ended, Duration.ofNanos(System.nanoTime() - started));
            }
        });
    }

    private void record(Observation observation, Provider provider, Press ended, Duration time) {
        Measured result = ended.outcome().measured();
        observation.lowCardinalityKeyValue(RESULT, label(result));
        observation.lowCardinalityKeyValue(WAITED, Boolean.toString(ended.waited()));
        boolean good = GOOD.contains(result);
        if (!good) {
            observation.error(new PressFailure(result));
        }
        meters.counter(PRESSES, PROVIDER, provider.name(), RESULT, label(result))
                .increment();
        Timer.builder(TIMES)
                .description("Time of the requests for a booking link")
                .tag(PROVIDER, provider.name())
                .publishPercentileHistogram()
                .register(meters)
                .record(time);
        log.atLevel(good ? Level.INFO : Level.WARN)
                .addKeyValue(PROVIDER, provider.name())
                .addKeyValue(RESULT, result)
                .addKeyValue(WAITED, ended.waited())
                .addKeyValue("latencyMs", time.toMillis())
                .log("booking link");
    }

    private static String label(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
