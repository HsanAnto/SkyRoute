package com.skyroute.search.application;

import com.skyroute.search.domain.ClaimState;
import com.skyroute.search.domain.PressOutcome;
import java.util.Objects;

/**
 * Marks that the lookup for one offer is running, or how it just ended, so that presses at the same time make one call
 * and get the same answer (BR5.3).
 *
 * @param holder the press that took it, the only one that may change it
 * @param answer what the holder answered, only for {@code NOT_STARTED}; otherwise {@code null}
 */
public record LookupClaim(String holder, ClaimState state, PressOutcome.Answer answer) {

    public LookupClaim {
        Objects.requireNonNull(holder, "holder");
        Objects.requireNonNull(state, "state");
    }

    public boolean running() {
        return state == ClaimState.RUNNING;
    }
}
