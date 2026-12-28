package com.skyroute.search.config;

import com.skyroute.search.domain.BestWeights;
import com.skyroute.search.domain.BreakerSettings;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.RetrySettings;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed search-service settings. A missing or invalid value stops start-up with a message naming the property
 * (BR6.2, NFR13.2, NFR13.8).
 *
 * @param exchangeRatesFile path of the exchange-rate file (C7)
 * @param ignav how to reach and use provider-ignav (C2)
 * @param serpapi the same for SerpApi
 * @param skyrouteAir the same for SkyRoute Air, which has no limit and is never stored
 * @param circuit when a provider that keeps failing is left alone
 * @param retry when a failed call is repeated once
 * @param bestWeights what counts for the best offer
 */
@Validated
@ConfigurationProperties(prefix = "skyroute.search")
public record SearchProperties(
        @NotBlank String exchangeRatesFile,
        @NotNull @Valid ProviderSettings ignav,
        @NotNull @Valid ProviderSettings serpapi,
        @NotNull @Valid ProviderSettings skyrouteAir,
        @NotNull BreakerSettings circuit,
        @NotNull RetrySettings retry,
        @NotNull BestWeights bestWeights) {

    @AssertTrue(
            message = "at least one provider must be active: skyroute.search.ignav.active, PROVIDER_SERPAPI_ACTIVE or"
                    + " PROVIDER_SKYROUTE_AIR_ACTIVE")
    public boolean isAnyProviderActive() {
        return missing() || providers().values().stream().anyMatch(settings -> Boolean.TRUE.equals(settings.active()));
    }

    /** Without its limits a provider would be called without any protection of its allowance. */
    @AssertTrue(
            message = "ignav needs lifetime-total, calls-already-used, daily-cap, failed-call-cap, cut-off-percent,"
                    + " cache-duration and link-timeout")
    public boolean isIgnavComplete() {
        return ignav == null
                || allSet(
                        ignav.lifetimeTotal(),
                        ignav.callsAlreadyUsed(),
                        ignav.dailyCap(),
                        ignav.failedCallCap(),
                        ignav.cutOffPercent(),
                        ignav.cacheDuration(),
                        ignav.linkTimeout());
    }

    @AssertTrue(message = "serpapi needs monthly-limit, daily-cap, failed-call-cap, cut-off-percent and cache-duration")
    public boolean isSerpapiComplete() {
        return serpapi == null
                || allSet(
                        serpapi.monthlyLimit(),
                        serpapi.dailyCap(),
                        serpapi.failedCallCap(),
                        serpapi.cutOffPercent(),
                        serpapi.cacheDuration());
    }

    @AssertTrue(message = "skyroute-air has no limits and no cache-duration, so none may be set")
    public boolean isSkyrouteAirWithoutLimits() {
        return skyrouteAir == null || (skyrouteAir.hasNoLimit() && skyrouteAir.cacheDuration() == null);
    }

    @AssertTrue(message = "skyroute.search.retry.window must be shorter than the time limit of every provider")
    public boolean isRetryWindowShorterThanEveryLimit() {
        return missing()
                || retry == null
                || providers().values().stream()
                        .map(ProviderSettings::searchTimeout)
                        .allMatch(limit -> limit == null || retry.window().compareTo(limit) < 0);
    }

    /** All of them, active or not, in the fixed order of the providers. */
    Map<Provider, ProviderSettings> providers() {
        Map<Provider, ProviderSettings> providers = new EnumMap<>(Provider.class);
        providers.put(Provider.IGNAV, ignav);
        providers.put(Provider.SERPAPI, serpapi);
        providers.put(Provider.SKYROUTE_AIR, skyrouteAir);
        return providers;
    }

    private boolean missing() {
        return !allSet(ignav, serpapi, skyrouteAir);
    }

    private static boolean allSet(Object... values) {
        return Stream.of(values).allMatch(Objects::nonNull);
    }
}
