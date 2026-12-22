package com.skyroute.search.domain;

/** How one provider did in a search (C1). {@code CIRCUIT_OPEN} joins in phase 2 with the circuit breaker. */
public enum ProviderStatus {
    OK,
    TIMEOUT,
    ERROR,
    SKIPPED_QUOTA
}
