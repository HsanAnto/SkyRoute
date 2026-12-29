package com.skyroute.search.application;

/** The states of the circuit of one provider (BR2.1 to BR2.4); also the {@code state} label of its metric. */
public enum CircuitState {
    CLOSED,

    /** The provider is left alone. It stays the state after that time, until the next search tries the provider. */
    OPEN,

    /** One search is trying the provider. */
    TRIAL
}
