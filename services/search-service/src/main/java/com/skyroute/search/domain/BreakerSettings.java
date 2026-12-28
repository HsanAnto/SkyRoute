package com.skyroute.search.domain;

import java.time.Duration;

/**
 * When a provider is left alone after repeated failures; the same for every provider (BR2.1).
 *
 * @param callsObserved how many of the last calls are looked at; fewer are never judged
 * @param failurePercent share of them that must have failed
 * @param openDuration how long the provider is not called
 */
public record BreakerSettings(int callsObserved, int failurePercent, Duration openDuration) {

    private static final int HUNDRED = 100;

    public BreakerSettings {
        if (callsObserved < 1) {
            throw new IllegalArgumentException("callsObserved must be greater than 0");
        }
        if (failurePercent < 1 || failurePercent > HUNDRED) {
            throw new IllegalArgumentException("failurePercent must be from 1 to 100");
        }
        if (openDuration == null || !openDuration.isPositive()) {
            throw new IllegalArgumentException("openDuration must be greater than 0");
        }
    }
}
