package com.skyroute.search.domain;

import java.time.Duration;

/**
 * When a failed provider call is repeated once; the same for every provider (BR1.4).
 *
 * @param window a failure that comes later than this after the first call started is not repeated
 * @param pause time between the failure and the second call, part of the provider's time budget
 */
public record RetrySettings(Duration window, Duration pause) {

    public RetrySettings {
        if (window == null || !window.isPositive()) {
            throw new IllegalArgumentException("window must be greater than 0");
        }
        if (pause == null || !pause.isPositive()) {
            throw new IllegalArgumentException("pause must be greater than 0");
        }
    }
}
