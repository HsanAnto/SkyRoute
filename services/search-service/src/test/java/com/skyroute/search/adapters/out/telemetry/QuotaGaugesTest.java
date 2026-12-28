package com.skyroute.search.adapters.out.telemetry;

import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.search.application.QuotaLimit;
import com.skyroute.search.application.StoreUnavailableException;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderProfile;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** NFR11.11: use and cut-off of each limit the provider has, and a gap while the counters cannot be read. */
class QuotaGaugesTest {

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final AtomicReference<Map<QuotaLimit, Long>> counters = new AtomicReference<>();
    private final ProviderProfile profile = new ProviderProfile(
            Provider.IGNAV, Duration.ofSeconds(3), Duration.ofMinutes(30), 1000, 0, null, 30, 20, 90);
    private final QuotaGauges gauges = gauges(profile);

    private QuotaGauges gauges(ProviderProfile of) {
        return new QuotaGauges(
                of,
                () -> {
                    if (counters.get() == null) {
                        throw new StoreUnavailableException("down", null);
                    }
                    return counters.get();
                },
                meters);
    }

    @Test
    void showsUseAndCutOffOfEachLimit() {
        counters.set(
                Map.of(QuotaLimit.LIFETIME, 450L, QuotaLimit.MONTH, 9L, QuotaLimit.DAY, 3L, QuotaLimit.FAILED, 1L));

        gauges.refresh();

        assertThat(gauge("skyroute.quota.used", "lifetime")).isEqualTo(450);
        assertThat(gauge("skyroute.quota.cutoff", "lifetime")).isEqualTo(900);
        assertThat(gauge("skyroute.quota.used", "day")).isEqualTo(3);
        assertThat(gauge("skyroute.quota.cutoff", "day")).isEqualTo(30);
        assertThat(gauge("skyroute.quota.used", "failed")).isEqualTo(1);
        assertThat(gauge("skyroute.quota.cutoff", "failed")).isEqualTo(20);
        assertThat(meters.find("skyroute.quota.used").tag("limit", "month").gauge())
                .as("no monthly limit is set")
                .isNull();
    }

    @Test
    void theLifetimeUseIncludesTheCallsAlreadyUsedAndNothingElseChanges() {
        meters.clear();
        QuotaGauges withTwo = gauges(new ProviderProfile(
                Provider.IGNAV, Duration.ofSeconds(3), Duration.ofMinutes(30), 1000, 2, null, 30, 20, 90));
        assertThat(gauge("skyroute.quota.used", "lifetime"))
                .as("before the first read")
                .isNaN();
        counters.set(Map.of(QuotaLimit.LIFETIME, 7L, QuotaLimit.MONTH, 5L, QuotaLimit.DAY, 3L, QuotaLimit.FAILED, 1L));

        withTwo.refresh();

        assertThat(gauge("skyroute.quota.used", "lifetime")).isEqualTo(9);
        assertThat(gauge("skyroute.quota.cutoff", "lifetime")).isEqualTo(900);
        assertThat(gauge("skyroute.quota.used", "day")).isEqualTo(3);
        assertThat(gauge("skyroute.quota.used", "failed")).isEqualTo(1);
    }

    @Test
    void isNotANumberBeforeTheFirstReadAndWhileTheCountersCannotBeRead() {
        assertThat(gauge("skyroute.quota.used", "lifetime")).isNaN();
        counters.set(Map.of(QuotaLimit.LIFETIME, 1L));
        gauges.refresh();
        assertThat(gauge("skyroute.quota.used", "lifetime")).isEqualTo(1);

        counters.set(null);
        gauges.refresh();

        assertThat(gauge("skyroute.quota.used", "lifetime")).isNaN();
    }

    private double gauge(String name, String limit) {
        return meters.get(name)
                .tag("provider", "IGNAV")
                .tag("limit", limit)
                .gauge()
                .value();
    }
}
