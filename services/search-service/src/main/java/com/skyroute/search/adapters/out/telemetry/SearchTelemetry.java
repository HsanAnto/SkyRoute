package com.skyroute.search.adapters.out.telemetry;

import com.skyroute.search.application.CacheRead;
import com.skyroute.search.application.CircuitState;
import com.skyroute.search.application.OutcomeReason;
import com.skyroute.search.application.ProviderRun;
import com.skyroute.search.application.SearchMetricsPort;
import com.skyroute.search.application.SiteAnswer;
import com.skyroute.search.domain.LeftOutReason;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderOutcome;
import com.skyroute.search.domain.ProviderProfile;
import com.skyroute.search.domain.ProviderStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
import org.slf4j.spi.LoggingEventBuilder;

/**
 * Metrics, spans and log lines of the searches (BR3.8, NFR11.1 to NFR11.5). Every label comes from an enumeration
 * (NFR15.2), and only the active providers have metrics.
 */
public class SearchTelemetry implements SearchMetricsPort {

    /** Name of the span around the whole part of one provider. */
    public static final String SITE_SPAN = "provider.search";

    /** Name of the span around one call to a provider. */
    public static final String CALL_SPAN = "provider.call";

    static final String CALLS = "skyroute.provider.search";
    static final String OUTCOMES = "skyroute.provider.outcomes";
    static final String RETRIES = "skyroute.provider.retries";
    static final String CIRCUIT = "skyroute.circuit.state";
    static final String CACHE_READS = "skyroute.cache.reads";
    static final String LEFT_OUT = "skyroute.offers.left.out";
    static final String NOT_GROUPED = "skyroute.offers.not.grouped";

    private static final String PROVIDER = "provider";
    private static final String STATUS = "status";
    private static final String REASON = "reason";

    private static final Logger log = LoggerFactory.getLogger(SearchTelemetry.class);

    private final ObservationRegistry observations;
    private final MeterRegistry meters;

    /**
     * Every series is published from the start with 0: Prometheus cannot see the increase of one that appears with its
     * first value.
     *
     * @param active the active providers
     */
    public SearchTelemetry(ObservationRegistry observations, MeterRegistry meters, List<ProviderProfile> active) {
        this.observations = observations;
        this.meters = meters;
        active.forEach(this::startAtZero);
    }

    private void startAtZero(ProviderProfile profile) {
        Provider provider = profile.provider();
        timer(provider);
        retries(provider);
        notGrouped(provider);
        for (ProviderStatus status : ProviderStatus.values()) {
            outcomes(provider, status);
        }
        for (LeftOutReason reason : LeftOutReason.values()) {
            leftOut(provider, reason);
        }
        if (profile.stored()) {
            for (CacheRead result : CacheRead.values()) {
                cacheReads(provider, result);
            }
        }
    }

    /** Publishes the state of a circuit: 1 for the present one and 0 for the others. */
    public void watchCircuit(Provider provider, Supplier<CircuitState> present) {
        for (CircuitState state : CircuitState.values()) {
            Gauge.builder(CIRCUIT, () -> present.get() == state ? 1 : 0)
                    .description("State of the circuit of a provider")
                    .tag(PROVIDER, provider.name())
                    .tag("state", label(state))
                    .strongReference(true)
                    .register(meters);
        }
    }

    /** Marks a span as failed; it has no stack trace, because the reason says everything. */
    private static final class ProviderFailure extends RuntimeException {
        private ProviderFailure(ProviderStatus status, OutcomeReason reason) {
            super(status + ": " + reason, null, false, false);
        }
    }

    @Override
    public void cacheRead(Provider provider, CacheRead result) {
        cacheReads(provider, result).increment();
    }

    @Override
    public SiteAnswer observeSite(Provider provider, Supplier<SiteAnswer> part) {
        Observation observation = span(SITE_SPAN, provider);
        return inside(observation, part, answer -> {
            observation.lowCardinalityKeyValue(
                    "from_cache", Boolean.toString(answer.run().fromCache()));
            return answer.run();
        });
    }

    @Override
    public ProviderRun observeCall(Provider provider, int attempt, Supplier<ProviderRun> call) {
        Observation observation =
                span(CALL_SPAN, provider).lowCardinalityKeyValue("attempt", Integer.toString(attempt));
        return inside(observation, () -> timer(provider).record(call), Function.identity());
    }

    private Observation span(String name, Provider provider) {
        return Observation.createNotStarted(name, observations)
                .contextualName(name)
                .lowCardinalityKeyValue(PROVIDER, provider.name());
    }

    /** The span ends with the status of the run; without one, an error of this service ended it. */
    private static <T> T inside(Observation observation, Supplier<T> work, Function<T, ProviderRun> runOf) {
        ProviderStatus status = ProviderStatus.ERROR;
        OutcomeReason reason = OutcomeReason.UNEXPECTED;
        observation.start();
        try (Observation.Scope scope = observation.openScope()) {
            T result = work.get();
            ProviderRun run = runOf.apply(result);
            status = run.status();
            reason = run.reason();
            return result;
        } finally {
            observation.lowCardinalityKeyValue(STATUS, status.name());
            if (status != ProviderStatus.OK) {
                observation.error(new ProviderFailure(status, reason));
            }
            observation.stop();
        }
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
        count(report);
        write(report);
    }

    private void count(OutcomeReport report) {
        Provider provider = report.outcome().provider();
        outcomes(provider, report.outcome().status()).increment();
        if (report.attempts() > 1) {
            retries(provider).increment();
        }
        report.leftOut().forEach((reason, offers) -> leftOut(provider, reason).increment(offers));
        if (report.notGrouped() > 0) {
            notGrouped(provider).increment(report.notGrouped());
        }
    }

    private static void write(OutcomeReport report) {
        ProviderOutcome outcome = report.outcome();
        LoggingEventBuilder line = log.atLevel(level(outcome.status()))
                .addKeyValue(PROVIDER, outcome.provider())
                .addKeyValue(STATUS, outcome.status())
                .addKeyValue("latencyMs", outcome.latencyMs())
                .addKeyValue("attempts", report.attempts())
                .addKeyValue("received", report.received())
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

    /** The opening of a circuit has its own warning, so the searches it stops need none (NFR11.3). */
    private static Level level(ProviderStatus status) {
        return status == ProviderStatus.OK || status == ProviderStatus.CIRCUIT_OPEN ? Level.INFO : Level.WARN;
    }

    private Timer timer(Provider provider) {
        return Timer.builder(CALLS)
                .description("Time of the calls to a provider adapter")
                .tag(PROVIDER, provider.name())
                .publishPercentileHistogram()
                .register(meters);
    }

    private Counter outcomes(Provider provider, ProviderStatus status) {
        return meters.counter(OUTCOMES, PROVIDER, provider.name(), STATUS, status.name());
    }

    private Counter retries(Provider provider) {
        return meters.counter(RETRIES, PROVIDER, provider.name());
    }

    private Counter cacheReads(Provider provider, CacheRead result) {
        return meters.counter(CACHE_READS, PROVIDER, provider.name(), "result", label(result));
    }

    private Counter leftOut(Provider provider, LeftOutReason reason) {
        return meters.counter(LEFT_OUT, PROVIDER, provider.name(), REASON, label(reason));
    }

    private Counter notGrouped(Provider provider) {
        return meters.counter(NOT_GROUPED, PROVIDER, provider.name());
    }

    private static String label(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
