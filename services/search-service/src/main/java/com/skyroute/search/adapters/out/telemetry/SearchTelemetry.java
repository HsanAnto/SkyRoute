package com.skyroute.search.adapters.out.telemetry;

import com.skyroute.search.application.CacheRead;
import com.skyroute.search.application.OutcomeReason;
import com.skyroute.search.application.ProviderRun;
import com.skyroute.search.application.SearchMetricsPort;
import com.skyroute.search.domain.LeftOutReason;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderOutcome;
import com.skyroute.search.domain.ProviderStatus;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
import org.slf4j.spi.LoggingEventBuilder;

/**
 * Metrics, spans and log lines of the searches (BR3.8, NFR11.2, NFR11.4, NFR11.7 to NFR11.10). Every label comes from
 * an enumeration (NFR15.2).
 */
public class SearchTelemetry implements SearchMetricsPort {

    /** Name of the span around the part of a search that gets the offers. */
    public static final String OBSERVATION = "provider.search";

    static final String CALLS = "skyroute.provider.search";
    static final String OUTCOMES = "skyroute.provider.outcomes";
    static final String CACHE_READS = "skyroute.cache.reads";
    static final String LEFT_OUT = "skyroute.offers.left.out";

    private static final String PROVIDER = "provider";
    private static final String STATUS = "status";
    private static final String REASON = "reason";

    private static final Logger log = LoggerFactory.getLogger(SearchTelemetry.class);

    private final ObservationRegistry observations;
    private final MeterRegistry meters;

    public SearchTelemetry(ObservationRegistry observations, MeterRegistry meters) {
        this.observations = observations;
        this.meters = meters;
    }

    /** Marks a span as failed; it has no stack trace, because the reason says everything. */
    private static final class ProviderFailure extends RuntimeException {
        private ProviderFailure(ProviderStatus status, OutcomeReason reason) {
            super(status + ": " + reason, null, false, false);
        }
    }

    @Override
    public void cacheRead(Provider provider, CacheRead result) {
        meters.counter(CACHE_READS, PROVIDER, provider.name(), "result", label(result))
                .increment();
    }

    @Override
    public ProviderRun observe(Provider provider, boolean fromCache, Supplier<ProviderRun> run) {
        Observation observation = Observation.createNotStarted(OBSERVATION, observations)
                .contextualName(OBSERVATION)
                .lowCardinalityKeyValue(PROVIDER, provider.name())
                .lowCardinalityKeyValue("from_cache", Boolean.toString(fromCache));
        return observation.observe(() -> {
            ProviderRun result = fromCache ? run.get() : timer(provider).record(run);
            observation.lowCardinalityKeyValue(STATUS, result.status().name());
            if (result.status() != ProviderStatus.OK) {
                observation.error(new ProviderFailure(result.status(), result.reason()));
            }
            return result;
        });
    }

    @Override
    public void unexpectedError(Provider provider, Throwable error) {
        log.atError()
                .addKeyValue(PROVIDER, provider.name())
                .setCause(error)
                .log("unexpected error in the part of a provider");
    }

    @Override
    public void outcome(OutcomeReport report) {
        ProviderOutcome outcome = report.outcome();
        String provider = outcome.provider().name();
        meters.counter(OUTCOMES, PROVIDER, provider, STATUS, outcome.status().name())
                .increment();
        for (Map.Entry<LeftOutReason, Integer> leftOut : report.leftOut().entrySet()) {
            meters.counter(LEFT_OUT, PROVIDER, provider, REASON, label(leftOut.getKey()))
                    .increment(leftOut.getValue());
        }
        LoggingEventBuilder line = log.atLevel(outcome.status() == ProviderStatus.OK ? Level.INFO : Level.WARN)
                .addKeyValue(PROVIDER, provider)
                .addKeyValue(STATUS, outcome.status())
                .addKeyValue("latencyMs", outcome.latencyMs())
                .addKeyValue("offers", outcome.offers())
                .addKeyValue(
                        "leftOut",
                        report.leftOut().values().stream()
                                .mapToInt(Integer::intValue)
                                .sum())
                .addKeyValue("fromCache", outcome.fromCache());
        if (report.reason() != null) {
            line = line.addKeyValue(REASON, report.reason());
        }
        line.log("provider outcome");
    }

    private Timer timer(Provider provider) {
        return Timer.builder(CALLS)
                .description("Time of the calls to a provider adapter")
                .tag(PROVIDER, provider.name())
                .publishPercentileHistogram()
                .register(meters);
    }

    private static String label(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
