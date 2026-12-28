package com.skyroute.search.domain;

import java.time.Duration;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.stream.Stream;

/**
 * How the service treats one active provider. A limit that is {@code null} does not exist.
 *
 * @param provider the provider
 * @param timeBudget longest time for one call
 * @param cacheDuration how long its results are stored; {@code null} means never
 * @param lifetimeTotal successful real calls it allows ever
 * @param callsAlreadyUsed real calls of the lifetime total that the counter does not hold (BR6.1)
 * @param monthlyLimit successful real calls it allows in a month
 * @param dailyCap successful real calls SkyRoute allows itself in a day
 * @param failedCallCap failed calls SkyRoute allows itself in a day (BR5.7)
 * @param cutOffPercent share of the total and of the monthly limit that is used (BR5.2)
 */
public record ProviderProfile(
        Provider provider,
        Duration timeBudget,
        Duration cacheDuration,
        Integer lifetimeTotal,
        int callsAlreadyUsed,
        Integer monthlyLimit,
        Integer dailyCap,
        Integer failedCallCap,
        int cutOffPercent) {

    private static final int HUNDRED = 100;

    public ProviderProfile {
        Objects.requireNonNull(provider, "provider");
        positive("timeBudget", timeBudget == null || !timeBudget.isPositive() ? 0 : 1);
        positive("cacheDuration", cacheDuration != null && !cacheDuration.isPositive() ? 0 : 1);
        positive("lifetimeTotal", lifetimeTotal);
        positive("monthlyLimit", monthlyLimit);
        positive("dailyCap", dailyCap);
        positive("failedCallCap", failedCallCap);
        if (callsAlreadyUsed < 0) {
            throw new IllegalArgumentException("callsAlreadyUsed must be 0 or more");
        }
        if (callsAlreadyUsed > 0 && lifetimeTotal == null) {
            throw new IllegalArgumentException("callsAlreadyUsed needs a lifetimeTotal");
        }
        if (cutOffPercent < 1 || cutOffPercent > HUNDRED) {
            throw new IllegalArgumentException("cutOffPercent must be from 1 to 100");
        }
    }

    /** True when the provider has a limit, so that every call needs a reservation. */
    public boolean metered() {
        return Stream.of(lifetimeTotal, monthlyLimit, dailyCap, failedCallCap).anyMatch(Objects::nonNull);
    }

    public boolean stored() {
        return cacheDuration != null;
    }

    public OptionalLong lifetimeCutOff() {
        return share(lifetimeTotal);
    }

    /** What the calls already used leave of the cut-off for the counter, never under 0 (BR6.1). */
    public OptionalLong lifetimeCounterLimit() {
        OptionalLong cutOff = lifetimeCutOff();
        return cutOff.isEmpty() ? cutOff : OptionalLong.of(Math.max(0, cutOff.getAsLong() - callsAlreadyUsed));
    }

    /** @param counted calls the lifetime counter holds */
    public long lifetimeUsed(long counted) {
        return counted + callsAlreadyUsed;
    }

    /** True when the calls already used reach the cut-off by themselves, so that the provider is always skipped. */
    public boolean usedUpBeforeTheFirstCall() {
        OptionalLong limit = lifetimeCounterLimit();
        return limit.isPresent() && limit.getAsLong() == 0;
    }

    public OptionalLong monthCutOff() {
        return share(monthlyLimit);
    }

    public OptionalLong dayCutOff() {
        return whole(dailyCap);
    }

    public OptionalLong failedCutOff() {
        return whole(failedCallCap);
    }

    private OptionalLong share(Integer limit) {
        return limit == null ? OptionalLong.empty() : OptionalLong.of((long) limit * cutOffPercent / HUNDRED);
    }

    private static OptionalLong whole(Integer limit) {
        return limit == null ? OptionalLong.empty() : OptionalLong.of(limit);
    }

    private static void positive(String name, Integer value) {
        if (value != null && value < 1) {
            throw new IllegalArgumentException(name + " must be greater than 0");
        }
    }
}
