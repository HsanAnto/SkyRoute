package com.skyroute.search.config;

import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderProfile;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Duration;
import java.util.stream.Stream;
import org.hibernate.validator.constraints.time.DurationMin;

/**
 * One provider: whether it is asked, where its adapter is and how much of its allowance is used. A limit that is not
 * set does not exist; {@link SearchProperties} checks that no provider misses the limits it needs.
 *
 * @param active false when the provider is neither asked nor listed
 * @param baseUrl base URL of the adapter, without {@code /internal/v1}; only an active provider needs it
 * @param searchTimeout longest time for its part of a search, the retry included (C2)
 * @param linkTimeout longest time for looking up one booking link, connect included (C2)
 * @param connectTimeout longest time to connect, inside the other two
 * @param cacheDuration how long its results are stored; not set means never
 * @param lifetimeTotal successful real calls it allows ever
 * @param callsAlreadyUsed real calls it has received that the lifetime counter does not hold (BR6.1)
 * @param monthlyLimit successful real calls it allows in a UTC month
 * @param dailyCap successful real calls SkyRoute allows itself in a UTC day
 * @param failedCallCap failed calls SkyRoute allows itself in a UTC day
 * @param cutOffPercent share of the lifetime total and of the monthly limit that is used
 */
public record ProviderSettings(
        @NotNull Boolean active,

        @Pattern(regexp = "|https?://.+", message = "must be an http address")
        String baseUrl,

        @NotNull @DurationMin(millis = 1) Duration searchTimeout,
        @DurationMin(millis = 1) Duration linkTimeout,
        @NotNull @DurationMin(millis = 1) Duration connectTimeout,
        @DurationMin(millis = 1) Duration cacheDuration,
        @Min(1) Integer lifetimeTotal,

        @Min(value = 0, message = "IGNAV_CALLS_ALREADY_USED must be a whole number of 0 or more")
        Integer callsAlreadyUsed,

        @Min(1) Integer monthlyLimit,
        @Min(1) Integer dailyCap,
        @Min(1) Integer failedCallCap,
        @Min(1) @Max(100) Integer cutOffPercent) {

    @AssertTrue(message = "an active provider needs the address of its adapter in base-url")
    public boolean isBaseUrlPresent() {
        return !Boolean.TRUE.equals(active) || (baseUrl != null && !baseUrl.isBlank());
    }

    /** A connection that may take the whole time would leave none for the answer, so the start stops. */
    @AssertTrue(
            message = "PROVIDER_SEARCH_TIMEOUT_MS, PROVIDER_LINK_TIMEOUT_MS, PROVIDER_SERPAPI_TIMEOUT_MS and"
                    + " PROVIDER_SKYROUTE_AIR_TIMEOUT_MS must be longer than the connect limit")
    public boolean isConnectTimeoutTheShortest() {
        return Stream.of(searchTimeout, linkTimeout == null ? searchTimeout : linkTimeout)
                .allMatch(limit -> limit == null || connectTimeout == null || limit.compareTo(connectTimeout) > 0);
    }

    boolean hasNoLimit() {
        return lifetimeTotal == null && monthlyLimit == null && dailyCap == null && failedCallCap == null;
    }

    ProviderProfile toProfile(Provider provider) {
        return new ProviderProfile(
                provider,
                searchTimeout,
                cacheDuration,
                lifetimeTotal,
                callsAlreadyUsed == null ? 0 : callsAlreadyUsed,
                monthlyLimit,
                dailyCap,
                failedCallCap,
                cutOffPercent == null ? 100 : cutOffPercent);
    }
}
