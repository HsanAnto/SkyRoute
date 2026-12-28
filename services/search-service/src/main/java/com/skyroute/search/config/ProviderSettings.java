package com.skyroute.search.config;

import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderProfile;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Duration;
import java.util.stream.Stream;
import org.hibernate.validator.constraints.time.DurationMin;

/**
 * One provider: where its adapter is and how much of its allowance is used.
 *
 * @param baseUrl base URL of the adapter, without {@code /internal/v1}
 * @param searchTimeout longest time for one search, connect included (C2)
 * @param linkTimeout longest time for looking up one booking link, connect included (C2)
 * @param connectTimeout longest time to connect, inside the other two
 * @param cacheDuration how long its results are stored
 * @param lifetimeTotal successful real calls it allows ever
 * @param callsAlreadyUsed real calls it has received that the lifetime counter does not hold (BR6.1)
 * @param dailyCap successful real calls SkyRoute allows itself in a UTC day
 * @param failedCallCap failed calls SkyRoute allows itself in a UTC day
 * @param cutOffPercent share of the lifetime total that is used
 */
public record ProviderSettings(
        @NotBlank @Pattern(regexp = "https?://.+", message = "must be an http address")
        String baseUrl,

        @NotNull @DurationMin(millis = 1) Duration searchTimeout,
        @NotNull @DurationMin(millis = 1) Duration linkTimeout,
        @NotNull @DurationMin(millis = 1) Duration connectTimeout,
        @NotNull @DurationMin(millis = 1) Duration cacheDuration,
        @NotNull @Min(1) Integer lifetimeTotal,

        @NotNull @Min(value = 0, message = "IGNAV_CALLS_ALREADY_USED must be a whole number of 0 or more")
        Integer callsAlreadyUsed,

        @NotNull @Min(1) Integer dailyCap,
        @NotNull @Min(1) Integer failedCallCap,
        @NotNull @Min(1) @Max(100) Integer cutOffPercent) {

    /** A connection that may take the whole time would leave none for the answer, so the start stops. */
    @AssertTrue(
            message = "PROVIDER_SEARCH_TIMEOUT_MS and PROVIDER_LINK_TIMEOUT_MS must be longer than the connect limit")
    public boolean isConnectTimeoutTheShortest() {
        return Stream.of(searchTimeout, linkTimeout)
                .allMatch(limit -> limit == null || connectTimeout == null || limit.compareTo(connectTimeout) > 0);
    }

    public ProviderProfile toProfile(Provider provider) {
        return new ProviderProfile(
                provider,
                searchTimeout,
                cacheDuration,
                lifetimeTotal,
                callsAlreadyUsed,
                null,
                dailyCap,
                failedCallCap,
                cutOffPercent);
    }
}
