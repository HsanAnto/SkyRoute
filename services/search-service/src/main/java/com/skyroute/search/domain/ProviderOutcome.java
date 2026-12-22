package com.skyroute.search.domain;

/**
 * What happened with one provider in one search (C1 ProviderStatus).
 *
 * @param provider the provider
 * @param status the outcome
 * @param offers offers returned for it; 0 unless the status is {@code OK}
 * @param fromCache true only when the offers came from a stored result
 * @param latencyMs time it took, measured with a clock that never goes back
 */
public record ProviderOutcome(Provider provider, ProviderStatus status, int offers, boolean fromCache, long latencyMs) {

    public ProviderOutcome {
        if (offers < 0 || (offers > 0 && status != ProviderStatus.OK)) {
            throw new IllegalArgumentException("only a provider that answered has offers");
        }
        if (fromCache && status != ProviderStatus.OK) {
            throw new IllegalArgumentException("only a provider that answered can come from a stored result");
        }
        if (latencyMs < 0) {
            throw new IllegalArgumentException("latency cannot be negative");
        }
    }
}
