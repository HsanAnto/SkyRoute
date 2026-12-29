package com.skyroute.search.adapters.out.circuit;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.skyroute.search.application.CircuitPort.Pass;
import com.skyroute.search.application.CircuitState;
import com.skyroute.search.domain.BreakerSettings;
import com.skyroute.search.domain.Provider;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

/** BR2.1 to BR2.4 with the real library and a clock under control. */
class SiteCircuitTest {

    private static final BreakerSettings SETTINGS = new BreakerSettings(10, 50, Duration.ofSeconds(30));
    private static final Logger LOG = (Logger) LoggerFactory.getLogger(SiteCircuit.class);

    private final AtomicLong nanos = new AtomicLong(Long.MAX_VALUE - 5); // the real one may also pass its highest value
    private final SiteCircuit circuit = circuitOf(Provider.IGNAV);
    private final ListAppender<ILoggingEvent> lines = new ListAppender<>();

    @BeforeEach
    void readTheLog() {
        lines.start();
        LOG.addAppender(lines);
    }

    @AfterEach
    void stopReadingTheLog() {
        LOG.detachAppender(lines);
    }

    @Test
    void nineFailuresAreNotJudgedAndTheTenthOpensTheCircuit() {
        fail(9);
        assertThat(circuit.closed()).isTrue();

        fail(1);

        assertThat(circuit.closed()).isFalse();
        assertThat(circuit.take()).isEmpty();
    }

    @Test
    void halfOfTheLastTenCallsOpenIt() {
        succeed(5);
        fail(4);
        succeed(1);
        assertThat(circuit.closed()).isTrue();

        fail(1); // the last ten are now 4 good, 4 failed, 1 good, 1 failed

        assertThat(circuit.take()).isEmpty();
    }

    @Test
    void lessThanHalfNeverOpensIt() {
        IntStream.range(0, 20).forEach(i -> {
            fail(4);
            succeed(6);
        });

        assertThat(circuit.closed()).isTrue();
        assertThat(lines.list).isEmpty();
    }

    @Test
    void staysOpenFor30SecondsAndThenOneSearchTries() {
        fail(10);

        advance(Duration.ofSeconds(30));
        assertThat(circuit.take()).isEmpty();
        advance(Duration.ofMillis(1));
        Optional<Pass> trial = circuit.take();

        assertThat(trial).hasValueSatisfying(pass -> assertThat(pass.trial()).isTrue());
        assertThat(circuit.take()).as("while the trial runs").isEmpty();
        advance(Duration.ofHours(5));
        assertThat(circuit.take()).as("a trial has no limit of time here").isEmpty();
    }

    @Test
    void oneOf50SearchesAtOnceGetsTheTrial() throws Exception {
        for (int round = 0; round < 50; round++) {
            SiteCircuit fresh = circuitOf(Provider.SERPAPI);
            IntStream.range(0, 10).forEach(i -> fresh.take().orElseThrow().failed());
            advance(Duration.ofSeconds(31));

            assertThat(atOnce(50, fresh::take).stream().filter(Optional::isPresent))
                    .as("round %d", round)
                    .hasSize(1);
        }
    }

    @Test
    void aGoodTrialClosesItAndForgetsTheEarlierCalls() {
        fail(10);
        trial().good();

        assertThat(circuit.closed()).isTrue();
        fail(9);
        assertThat(circuit.closed()).as("nine calls are not judged").isTrue();
    }

    @Test
    void aFailedTrialOpensItForAnother30Seconds() {
        fail(10);
        trial().failed();

        advance(Duration.ofSeconds(30));
        assertThat(circuit.take()).isEmpty();
        advance(Duration.ofMillis(1));
        assertThat(circuit.take()).isPresent();
    }

    @Test
    void aTrialThatIsGivenBackIsLeftToTheNextSearch() {
        fail(10);
        trial().giveBack();

        Optional<Pass> next = circuit.take();

        assertThat(next).hasValueSatisfying(pass -> assertThat(pass.trial()).isTrue());
        assertThat(circuit.take()).isEmpty();
    }

    @Test
    void aPassEndsOnlyOnce() {
        fail(10);
        Pass first = trial();
        first.giveBack();
        first.giveBack();
        first.good();

        assertThat(circuit.closed()).isFalse();
        assertThat(circuit.take()).isPresent();
        assertThat(circuit.take())
                .as("given back twice must not let two through")
                .isEmpty();
    }

    @Test
    void aPassThatIsGivenBackDoesNotCount() {
        fail(9);
        IntStream.range(0, 20).forEach(i -> circuit.take().orElseThrow().giveBack());

        assertThat(circuit.closed()).isTrue();
        fail(1);
        assertThat(circuit.closed()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"good", "failed", "given back"})
    void aCallThatStartedBeforeTheCircuitOpenedChangesNothingWhenItEnds(String end) {
        Pass whileOpen = circuit.take().orElseThrow();
        Pass duringTheTrial = circuit.take().orElseThrow();
        Pass afterClosing = circuit.take().orElseThrow();
        fail(10);

        end(end).accept(whileOpen);
        assertThat(circuit.take()).isEmpty();

        Pass trial = trial();
        end(end).accept(duringTheTrial);
        assertThat(circuit.closed()).isFalse();
        assertThat(circuit.take()).as("still one trial").isEmpty();

        trial.good();
        end(end).accept(afterClosing);
        fail(9);
        assertThat(circuit.closed()).as("the late call is not one of the ten").isTrue();
    }

    @Test
    void aRetryGetsAPassOnlyWhileTheCircuitIsClosed() {
        assertThat(circuit.takeWhileClosed())
                .hasValueSatisfying(pass -> assertThat(pass.trial()).isFalse());

        fail(10);
        assertThat(circuit.takeWhileClosed()).isEmpty();
        advance(Duration.ofSeconds(31));
        assertThat(circuit.takeWhileClosed()).as("it never takes the trial").isEmpty();
        assertThat(circuit.take()).isPresent();
        assertThat(circuit.takeWhileClosed()).isEmpty();
    }

    @Test
    void theStateForTheMetricStaysOpenUntilASearchTriesTheSite() {
        assertThat(circuit.state()).isEqualTo(CircuitState.CLOSED);

        fail(10);
        assertThat(circuit.state()).isEqualTo(CircuitState.OPEN);
        advance(Duration.ofSeconds(31));
        assertThat(circuit.state()).as("nobody has asked yet").isEqualTo(CircuitState.OPEN);

        Pass trial = circuit.take().orElseThrow();
        assertThat(circuit.state()).isEqualTo(CircuitState.TRIAL);
        trial.good();
        assertThat(circuit.state()).isEqualTo(CircuitState.CLOSED);
    }

    @Test
    void everySiteHasItsOwnCircuit() {
        SiteCircuit other = circuitOf(Provider.SERPAPI);
        fail(10);

        assertThat(circuit.take()).isEmpty();
        assertThat(other.take()).isPresent();
    }

    @Test
    void manyCallsAtOnceNeverLetTwoTrialsThrough() throws Exception {
        AtomicLong running = new AtomicLong();
        AtomicLong most = new AtomicLong();
        atOnce(50, () -> {
            for (int i = 0; i < 2_000; i++) {
                int turn = i;
                circuit.take().ifPresent(pass -> {
                    if (pass.trial()) {
                        most.accumulateAndGet(running.incrementAndGet(), Math::max);
                        Thread.yield();
                        running.decrementAndGet();
                    }
                    end(List.of("good", "failed", "given back", "failed").get(turn % 4))
                            .accept(pass);
                });
                advance(Duration.ofMillis(20));
            }
            return null;
        });

        assertThat(most).hasValue(1);
    }

    @Test
    void saysOnceWhenItOpensAndWhenItCloses() {
        succeed(5);
        fail(5);
        assertThat(lines.list).singleElement().satisfies(line -> {
            assertThat(line.getLevel()).isEqualTo(Level.WARN);
            assertThat(line.getFormattedMessage()).isEqualTo("circuit opened");
            assertThat(fields(line)).isEqualTo("failedCalls=5 provider=IGNAV");
        });

        lines.list.clear();
        trial().failed();
        assertThat(lines.list).singleElement().satisfies(line -> {
            assertThat(line.getFormattedMessage()).isEqualTo("circuit opened");
            assertThat(fields(line)).isEqualTo("provider=IGNAV trialFailed=true");
        });

        lines.list.clear();
        trial().giveBack();
        assertThat(lines.list).as("a trial has no line of its own").isEmpty();
        circuit.take().orElseThrow().good();
        assertThat(lines.list).singleElement().satisfies(line -> {
            assertThat(line.getLevel()).isEqualTo(Level.INFO);
            assertThat(line.getFormattedMessage()).isEqualTo("circuit closed");
            assertThat(fields(line)).isEqualTo("provider=IGNAV");
        });
    }

    private SiteCircuit circuitOf(Provider provider) {
        return new SiteCircuit(provider, SETTINGS, nanos::get);
    }

    private void advance(Duration duration) {
        nanos.addAndGet(duration.toNanos());
    }

    private Pass trial() {
        advance(Duration.ofSeconds(31));
        Pass pass = circuit.take().orElseThrow();
        assertThat(pass.trial()).isTrue();
        return pass;
    }

    private void fail(int times) {
        IntStream.range(0, times).forEach(i -> circuit.take().orElseThrow().failed());
    }

    private void succeed(int times) {
        IntStream.range(0, times).forEach(i -> circuit.take().orElseThrow().good());
    }

    private static Consumer<Pass> end(String how) {
        return switch (how) {
            case "good" -> Pass::good;
            case "failed" -> Pass::failed;
            default -> Pass::giveBack;
        };
    }

    private static String fields(ILoggingEvent line) {
        return line.getKeyValuePairs().stream()
                .map(pair -> pair.key + "=" + pair.value)
                .sorted()
                .collect(Collectors.joining(" "));
    }

    private static <T> List<T> atOnce(int threads, Callable<T> task) throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            List<T> results = new ArrayList<>();
            for (Future<T> result : executor.invokeAll(
                    IntStream.range(0, threads).mapToObj(i -> task).toList())) {
                results.add(result.get());
            }
            return results;
        }
    }
}
