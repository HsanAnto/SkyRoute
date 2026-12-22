package com.skyroute.search.config;

import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderProfile;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;

/**
 * One provider: where its adapter is and how much of its allowance is used.
 *
 * @param baseUrl base URL of the adapter, without {@code /internal/v1}
 * @param timeout longest time for one call, connect included (C2)
 * @param connectTimeout longest time to connect, inside {@code timeout}
 * @param cacheDuration how long its results are stored
 * @param lifetimeTotal successful real calls it allows ever
 * @param dailyCap successful real calls SkyRoute allows itself in a UTC day
 * @param failedCallCap failed calls SkyRoute allows itself in a UTC day
 * @param cutOffPercent share of the lifetime total that is used
 */
public record ProviderSettings(
        @NotBlank @Pattern(regexp = "https?://.+", message = "must be an http address")
        String baseUrl,

        @NotNull @DurationMin(millis = 1) Duration timeout,
        @NotNull @DurationMin(millis = 1) Duration connectTimeout,
        @NotNull @DurationMin(millis = 1) Duration cacheDuration,
        @NotNull @Min(1) Integer lifetimeTotal,
        @NotNull @Min(1) Integer dailyCap,
        @NotNull @Min(1) Integer failedCallCap,
        @NotNull @Min(1) @Max(100) Integer cutOffPercent) {

    public ProviderProfile toProfile(Provider provider) {
        return new ProviderProfile(
                provider, timeout, cacheDuration, lifetimeTotal, null, dailyCap, failedCallCap, cutOffPercent);
    }
}
