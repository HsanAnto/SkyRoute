package com.skyroute.search.application;

import com.skyroute.search.domain.LeftOutReason;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderOutcome;
import java.util.Map;
import java.util.function.Supplier;

/** Measurements, log lines and spans of a search (BR3.8). Failed searches are measured too. */
public interface SearchMetricsPort {

    void cacheRead(Provider provider, CacheRead result);

    /** Runs the part of the search that gets the offers, inside its span. */
    ProviderRun observe(Provider provider, boolean fromCache, Supplier<ProviderRun> run);

    /** An error of this service in the part of one provider; it becomes an outcome of that provider only. */
    void unexpectedError(Provider provider, Throwable error);

    void outcome(OutcomeReport report);

    /**
     * One provider outcome with what is only known inside the service.
     *
     * @param reason why there are no offers, or {@code null}
     * @param leftOut offers left out, by reason
     */
    record OutcomeReport(ProviderOutcome outcome, OutcomeReason reason, Map<LeftOutReason, Integer> leftOut) {}
}
