package com.skyroute.search.domain;

/**
 * How one provider did in a search (C1 ProviderStatus).
 *
 * @param provider provider name; only {@code IGNAV} in phase 0
 * @param status the outcome
 * @param offers number of offers the provider returned
 * @param latencyMs time the call took, optional
 */
public record ProviderStatus(String provider, State status, int offers, Long latencyMs) {

    public static final String IGNAV = "IGNAV";

    public ProviderStatus {
        if (provider == null || provider.isBlank()) {
            throw new IllegalArgumentException("provider is required");
        }
        if (status == null) {
            throw new IllegalArgumentException("status is required");
        }
        if (offers < 0) {
            throw new IllegalArgumentException("offers cannot be negative");
        }
        if (latencyMs != null && latencyMs < 0) {
            throw new IllegalArgumentException("latency cannot be negative");
        }
    }

    /** Outcome of one provider call. */
    public enum State {
        OK,
        ERROR,
        TIMEOUT
    }
}
