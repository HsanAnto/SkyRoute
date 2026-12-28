package com.skyroute.search.application;

import java.util.Optional;

/**
 * Says whether searches may call one provider now (BR2.1 to BR2.4). A call needs a pass, and every pass must be ended:
 * a trial that never ends would keep the provider away for good.
 */
public interface CircuitPort {

    /** A pass for one call; nothing while the provider is left alone or another search is trying it. Never waits. */
    Optional<Pass> take();

    /** A pass for a retry: only while the circuit is closed, so that a retry is never the trial. Never waits. */
    Optional<Pass> takeWhileClosed();

    /** True when no failures have opened the circuit. */
    boolean closed();

    /**
     * The permission for one call. Only the first way to end it counts. One that was given while the circuit was closed
     * changes nothing when the circuit has opened since.
     */
    interface Pass {

        /** Whether this call decides if the provider works again. */
        boolean trial();

        void good();

        void failed();

        /** The call was not made, or its end says nothing about the provider. */
        void giveBack();
    }
}
