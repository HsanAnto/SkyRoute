package com.skyroute.search.adapters.out.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.skyroute.search.application.CircuitState;
import com.skyroute.search.application.OutcomeReason;
import com.skyroute.search.application.SearchMetricsPort.OutcomeReport;
import com.skyroute.search.domain.LeftOutReason;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderOutcome;
import com.skyroute.search.domain.ProviderProfile;
import com.skyroute.search.domain.ProviderStatus;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;

/** Names, labels and levels of what a search leaves behind (NFR11.1 to NFR11.5, NFR15.2). */
class SearchTelemetryTest {

    private static final Logger LOG = (Logger) LoggerFactory.getLogger(SearchTelemetry.class);

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final ObservationRegistry observations = ObservationRegistry.create();
    private final List<Observation.Context> spans = new ArrayList<>();
    private final SearchTelemetry telemetry = new SearchTelemetry(
            observations,
            meters,
            List.of(profile(Provider.IGNAV, Duration.ofMinutes(30)), profile(Provider.SKYROUTE_AIR, null)));
    private final ListAppender<ILoggingEvent> lines = new ListAppender<>();

    @BeforeEach
    void listen() {
        lines.start();
        LOG.addAppender(lines);
        observations.observationConfig().observationHandler(new ObservationHandler<>() {
            @Override
            public void onStop(Observation.Context context) {
                spans.add(context);
            }

            @Override
            public boolean supportsContext(Observation.Context context) {
                return true;
            }
        });
    }

    @AfterEach
    void stopListening() {
        LOG.detachAppender(lines);
    }

    @Test
    void anActiveSiteHasItsMetricsFromTheStartAndOneThatIsSwitchedOffHasNone() {
        assertThat(value("skyroute.provider.retries", "provider", "IGNAV")).isZero();
        assertThat(value("skyroute.offers.not.grouped", "provider", "SKYROUTE_AIR"))
                .isZero();
        assertThat(value("skyroute.provider.outcomes", "provider", "IGNAV", "status", "TIMEOUT"))
                .isZero();
        assertThat(value("skyroute.offers.left.out", "provider", "IGNAV", "reason", "same_flight"))
                .isZero();
        assertThat(meters.get("skyroute.provider.search")
                        .tag("provider", "IGNAV")
                        .timer()
                        .count())
                .isZero();
        assertThat(meters.find("skyroute.cache.reads")
                        .tag("provider", "SKYROUTE_AIR")
                        .counter())
                .as("never stored")
                .isNull();
        assertThat(meters.getMeters())
                .extracting(Meter::getId)
                .noneMatch(id -> "SERPAPI".equals(id.getTag("provider")));
    }

    @Test
    void countsARetryTheOffersNotGroupedAndThoseLeftOutByReason() {
        telemetry.outcome(new OutcomeReport(
                outcome(ProviderStatus.OK),
                null,
                2,
                9,
                Map.of(LeftOutReason.SAME_FLIGHT, 3, LeftOutReason.OVER_LIMIT, 1),
                2));
        telemetry.outcome(report(ProviderStatus.OK, null, 1));

        assertThat(value("skyroute.provider.retries", "provider", "IGNAV")).isEqualTo(1);
        assertThat(value("skyroute.offers.not.grouped", "provider", "IGNAV")).isEqualTo(2);
        assertThat(value("skyroute.offers.left.out", "provider", "IGNAV", "reason", "same_flight"))
                .isEqualTo(3);
        assertThat(value("skyroute.offers.left.out", "provider", "IGNAV", "reason", "over_limit"))
                .isEqualTo(1);
        assertThat(value("skyroute.provider.outcomes", "provider", "IGNAV", "status", "OK"))
                .isEqualTo(2);
    }

    @Test
    void theCircuitIsOneForItsPresentStateAndZeroForTheOthers() {
        AtomicReference<CircuitState> state = new AtomicReference<>(CircuitState.CLOSED);
        telemetry.watchCircuit(Provider.IGNAV, state::get);
        assertThat(circuit()).isEqualTo("closed=1 open=0 trial=0");

        state.set(CircuitState.OPEN);
        assertThat(circuit()).isEqualTo("closed=0 open=1 trial=0");

        state.set(CircuitState.TRIAL);
        assertThat(circuit()).isEqualTo("closed=0 open=0 trial=1");
    }

    @ParameterizedTest
    @CsvSource({
        "OK,            ,               INFO",
        "CIRCUIT_OPEN,  CIRCUIT_OPEN,   INFO",
        "SKIPPED_QUOTA, DAY_LIMIT,      WARN",
        "TIMEOUT,       TIMEOUT,        WARN",
        "ERROR,         SERVER_ERROR,   WARN"
    })
    void onlyASiteThatWasAskedAndFailedOrWasSkippedForItsAllowanceIsAWarning(
            ProviderStatus status, OutcomeReason reason, String level) {
        telemetry.outcome(report(status, reason, 1));

        assertThat(lines.list)
                .singleElement()
                .satisfies(line -> assertThat(line.getLevel()).isEqualTo(Level.toLevel(level)));
    }

    @Test
    void theLineTellsTheCallsAndTheOffersBeforeAnyWasLeftOut() {
        telemetry.outcome(new OutcomeReport(
                outcome(ProviderStatus.OK),
                null,
                2,
                9,
                Map.of(LeftOutReason.SAME_FLIGHT, 3, LeftOutReason.PRICE, 4),
                0));

        assertThat(lines.list).singleElement().satisfies(line -> {
            assertThat(line.getFormattedMessage()).isEqualTo("provider outcome");
            assertThat(line.getKeyValuePairs().stream()
                            .map(pair -> pair.key + "=" + pair.value)
                            .collect(Collectors.joining(" ")))
                    .isEqualTo("provider=IGNAV status=OK latencyMs=250 attempts=2 received=9 offers=2 leftOut=7"
                            + " fromCache=false");
        });
    }

    /** The message of the error could hold anything, so the span only says that it was unexpected. */
    @Test
    void anErrorOfThisServiceEndsBothSpansWithoutItsText() {
        assertThatThrownBy(() -> telemetry.observeSite(Provider.IGNAV, () -> {
                    telemetry.observeCall(Provider.IGNAV, 1, () -> {
                        throw new IllegalStateException("marker-internal-text");
                    });
                    return null;
                }))
                .hasMessage("marker-internal-text");

        assertThat(spans).extracting(Observation.Context::getName).containsExactly("provider.call", "provider.search");
        assertThat(spans).allSatisfy(span -> {
            assertThat(span.getLowCardinalityKeyValue("status").getValue()).isEqualTo("ERROR");
            assertThat(span.getError()).hasMessage("ERROR: UNEXPECTED").hasNoCause();
            assertThat(span.getError().getStackTrace()).isEmpty();
        });
        assertThat(meters.get("skyroute.provider.search")
                        .tag("provider", "IGNAV")
                        .timer()
                        .count())
                .isEqualTo(1);
    }

    private static OutcomeReport report(ProviderStatus status, OutcomeReason reason, int attempts) {
        return new OutcomeReport(outcome(status), reason, attempts, 0, Map.of(), 0);
    }

    private static ProviderOutcome outcome(ProviderStatus status) {
        return new ProviderOutcome(Provider.IGNAV, status, status == ProviderStatus.OK ? 2 : 0, false, 250);
    }

    private double value(String name, String... tags) {
        return meters.get(name).tags(tags).counter().count();
    }

    private String circuit() {
        return List.of("closed", "open", "trial").stream()
                .map(state -> state + "="
                        + (int) meters.get("skyroute.circuit.state")
                                .tag("provider", "IGNAV")
                                .tag("state", state)
                                .gauge()
                                .value())
                .collect(Collectors.joining(" "));
    }

    private static ProviderProfile profile(Provider provider, Duration cacheDuration) {
        return new ProviderProfile(provider, Duration.ofSeconds(4), cacheDuration, null, 0, null, null, null, 90);
    }
}
