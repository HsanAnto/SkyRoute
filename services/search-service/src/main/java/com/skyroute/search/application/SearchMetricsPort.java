package com.skyroute.search.application;

import com.skyroute.search.domain.LeftOutReason;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderOutcome;
import java.util.Map;
import java.util.function.Supplier;

/** Measurements, log lines and spans of a search (BR3.8). Failed searches are measured too. */
public interface SearchMetricsPort {

    void cacheRead(Provider provider, CacheRead result);

    /** Runs the whole part of one provider inside its span, stored or not. */
    SiteAnswer observeSite(Provider provider, Supplier<SiteAnswer> part);

    /**
     * Runs one call inside its span and measures its time.
     *
     * @param attempt 1, or 2 for the retry
     */
    ProviderRun observeCall(Provider provider, int attempt, Supplier<ProviderRun> call);

    /** An error of this service in the part of one provider; it becomes an outcome of that provider only. */
    void unexpectedError(Provider provider, Throwable error);

    void outcome(OutcomeReport report);

    /**
     * One provider outcome with what is only known inside the service.
     *
     * @param reason why there are no offers, or {@code null}
     * @param attempts calls made: 0, 1, or 2 with a retry
     * @param received offers the last call brought, before any was left out
     * @param leftOut offers left out, by reason
     * @param notGrouped offers shown alone because their flights cannot be compared (BR4.1)
     */
    record OutcomeReport(
            ProviderOutcome outcome,
            OutcomeReason reason,
            int attempts,
            int received,
            Map<LeftOutReason, Integer> leftOut,
            int notGrouped) {}
}
