package com.skyroute.search.adapters.out.circuit;

import com.skyroute.search.application.CircuitPort;
import com.skyroute.search.application.CircuitState;
import com.skyroute.search.domain.BreakerSettings;
import com.skyroute.search.domain.Provider;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreaker.State;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig.SlidingWindowType;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The circuit of one provider, in the memory of the service. The library decides when it opens, tries and closes. It
 * would also count a call that started before the circuit opened and ends later, so this class leaves those out: every
 * use is one step under a short lock, and a pass only counts in the period in which it was given.
 */
public class SiteCircuit implements CircuitPort {

    private static final Logger log = LoggerFactory.getLogger(SiteCircuit.class);

    /** The library wants a cause; the real one is already in the outcome of the provider. */
    private static final Throwable FAILED = new FailedCall();

    private final Provider provider;
    private final CircuitBreaker breaker;
    private final Object lock = new Object();

    /** Grows with every change of state; a pass of an earlier period changes nothing. */
    private long period;

    /** @param nanoTime a clock that never goes back, so that a corrected system time cannot keep a circuit open */
    public SiteCircuit(Provider provider, BreakerSettings settings, LongSupplier nanoTime) {
        this.provider = provider;
        this.breaker = CircuitBreaker.of(
                provider.name(),
                CircuitBreakerConfig.custom()
                        .slidingWindowType(SlidingWindowType.COUNT_BASED)
                        .slidingWindowSize(settings.callsObserved())
                        .minimumNumberOfCalls(settings.callsObserved())
                        .failureRateThreshold(settings.failurePercent())
                        .waitDurationInOpenState(settings.openDuration())
                        .permittedNumberOfCallsInHalfOpenState(1)
                        .maxWaitDurationInHalfOpenState(Duration.ZERO) // no limit: the pass always ends
                        .clock(new SteadyClock(nanoTime))
                        .build());
    }

    @Override
    public Optional<Pass> take() {
        synchronized (lock) {
            State before = breaker.getState();
            if (!breaker.tryAcquirePermission()) {
                return Optional.empty();
            }
            if (breaker.getState() != before) {
                period++; // from open to the trial
            }
            return Optional.of(new SitePass(period, breaker.getState() != State.CLOSED));
        }
    }

    @Override
    public Optional<Pass> takeWhileClosed() {
        synchronized (lock) {
            return closed() ? take() : Optional.empty();
        }
    }

    @Override
    public boolean closed() {
        synchronized (lock) {
            return breaker.getState() == State.CLOSED;
        }
    }

    /** For the metric; read without the lock, because a value of a moment ago is as good. */
    public CircuitState state() {
        return switch (breaker.getState()) {
            case CLOSED -> CircuitState.CLOSED;
            case HALF_OPEN -> CircuitState.TRIAL;
            default -> CircuitState.OPEN;
        };
    }

    private final class SitePass implements Pass {

        private final long givenIn;
        private final boolean trial;
        private boolean ended;

        private SitePass(long givenIn, boolean trial) {
            this.givenIn = givenIn;
            this.trial = trial;
        }

        @Override
        public boolean trial() {
            return trial;
        }

        @Override
        public void good() {
            end(() -> breaker.onSuccess(0, TimeUnit.NANOSECONDS));
        }

        @Override
        public void failed() {
            end(() -> breaker.onError(0, TimeUnit.NANOSECONDS, FAILED));
        }

        @Override
        public void giveBack() {
            end(breaker::releasePermission);
        }

        private void end(Runnable count) {
            State now;
            int failedCalls;
            synchronized (lock) {
                if (ended || givenIn != period) {
                    ended = true;
                    return;
                }
                ended = true;
                State before = breaker.getState();
                count.run();
                now = breaker.getState();
                if (now == before) {
                    return;
                }
                period++;
                failedCalls = breaker.getMetrics().getNumberOfFailedCalls();
            }
            report(now, failedCalls);
        }

        private void report(State now, int failedCalls) {
            if (now == State.CLOSED) {
                log.atInfo().addKeyValue("provider", provider).log("circuit closed");
            } else if (trial) {
                log.atWarn()
                        .addKeyValue("provider", provider)
                        .addKeyValue("trialFailed", true)
                        .log("circuit opened");
            } else {
                log.atWarn()
                        .addKeyValue("provider", provider)
                        .addKeyValue("failedCalls", failedCalls)
                        .log("circuit opened");
            }
        }
    }

    private static final class FailedCall extends RuntimeException {
        private FailedCall() {
            super("provider call failed", null, false, false);
        }
    }

    /** Time since the start of the service, as the only kind of clock the library accepts. */
    private static final class SteadyClock extends Clock {

        private final LongSupplier nanoTime;
        private final long start;

        private SteadyClock(LongSupplier nanoTime) {
            this.nanoTime = nanoTime;
            this.start = nanoTime.getAsLong();
        }

        @Override
        public Instant instant() {
            return Instant.EPOCH.plusNanos(nanoTime.getAsLong() - start);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
