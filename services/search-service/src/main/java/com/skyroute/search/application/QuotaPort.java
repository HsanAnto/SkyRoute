package com.skyroute.search.application;

import com.skyroute.search.domain.ProviderProfile;
import com.skyroute.search.domain.QuotaPeriods;
import java.util.concurrent.CompletableFuture;

/** The usage counters of the providers. */
public interface QuotaPort {

    /**
     * Takes one call from every limit in a single step, or changes nothing (BR5.1).
     *
     * @throws StoreUnavailableException if the counters cannot be read or changed; the provider must not be called
     */
    QuotaDecision reserve(ProviderProfile profile, QuotaPeriods periods);

    /**
     * Starts settling a reservation by the result of its call. A failure is already logged and counted when the
     * future completes; the call then stays counted.
     */
    CompletableFuture<Void> settle(Reservation reservation, CallResult result);
}
