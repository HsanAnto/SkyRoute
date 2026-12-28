package com.skyroute.search.adapters.out.telemetry;

import com.skyroute.search.application.QuotaLimit;
import com.skyroute.search.application.StoreUnavailableException;
import com.skyroute.search.domain.ProviderProfile;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

/**
 * Calls used and cut-off of every limit a provider has, read every 30 s (NFR11.11). The lifetime use includes the calls
 * already used (NFR11.7). While the counters cannot be read the gauge is not a number, which Prometheus shows as a gap
 * and not as 0.
 */
public class QuotaGauges implements SmartLifecycle {

    static final String USED = "skyroute.quota.used";
    static final String CUT_OFF = "skyroute.quota.cutoff";

    private static final Duration FIRST_READ = Duration.ofSeconds(3);
    private static final Duration EVERY = Duration.ofSeconds(30);

    private static final Logger log = LoggerFactory.getLogger(QuotaGauges.class);

    private final ProviderProfile profile;
    private final Supplier<Map<QuotaLimit, Long>> counters;
    private volatile Map<QuotaLimit, Long> lastRead = Map.of();
    private volatile ScheduledExecutorService schedule;

    /** @param counters reads the calls counted now against each limit of the provider */
    public QuotaGauges(ProviderProfile profile, Supplier<Map<QuotaLimit, Long>> counters, MeterRegistry meters) {
        this.profile = profile;
        this.counters = counters;
        Map<QuotaLimit, OptionalLong> cutOffs = new EnumMap<>(QuotaLimit.class);
        cutOffs.put(QuotaLimit.LIFETIME, profile.lifetimeCutOff());
        cutOffs.put(QuotaLimit.MONTH, profile.monthCutOff());
        cutOffs.put(QuotaLimit.DAY, profile.dayCutOff());
        cutOffs.put(QuotaLimit.FAILED, profile.failedCutOff());
        cutOffs.forEach((limit, cutOff) -> cutOff.ifPresent(value -> {
            register(meters, USED, "Calls counted against a limit", profile, limit, () -> callsCounted(limit));
            register(meters, CUT_OFF, "Calls a limit allows", profile, limit, () -> value);
        }));
    }

    private static void register(
            MeterRegistry meters,
            String name,
            String description,
            ProviderProfile profile,
            QuotaLimit limit,
            Supplier<Number> value) {
        Gauge.builder(name, value)
                .description(description)
                .tag("provider", profile.provider().name())
                .tag("limit", limit.name().toLowerCase(Locale.ROOT))
                .strongReference(true)
                .register(meters);
    }

    private double callsCounted(QuotaLimit limit) {
        Long calls = lastRead.get(limit);
        if (calls == null) {
            return Double.NaN;
        }
        return limit == QuotaLimit.LIFETIME ? profile.lifetimeUsed(calls) : calls;
    }

    void refresh() {
        try {
            lastRead = counters.get();
        } catch (StoreUnavailableException e) {
            lastRead = Map.of(); // already logged and counted by the Redis adapter
        } catch (RuntimeException e) {
            lastRead = Map.of();
            log.warn("Quota counters not readable", e); // thrown further, it would end the schedule
        }
    }

    @Override
    public void start() {
        schedule = Executors.newSingleThreadScheduledExecutor(
                Thread.ofVirtual().name("quota-gauges").factory());
        schedule.scheduleWithFixedDelay(this::refresh, FIRST_READ.toMillis(), EVERY.toMillis(), TimeUnit.MILLISECONDS);
    }

    @Override
    public void stop() {
        ScheduledExecutorService running = schedule;
        schedule = null;
        if (running != null) {
            running.shutdownNow();
        }
    }

    @Override
    public boolean isRunning() {
        return schedule != null;
    }
}
