package com.skyroute.search.application;

import com.skyroute.search.application.ProviderSearchPort.CallPlace;
import com.skyroute.search.application.SearchMetricsPort.OutcomeReport;
import com.skyroute.search.domain.Offer;
import com.skyroute.search.domain.OfferScreening;
import com.skyroute.search.domain.PriceConverter;
import com.skyroute.search.domain.ProviderOutcome;
import com.skyroute.search.domain.ProviderProfile;
import com.skyroute.search.domain.ProviderStatus;
import com.skyroute.search.domain.QuotaPeriods;
import com.skyroute.search.domain.SearchKey;
import com.skyroute.search.domain.SearchRequest;
import com.skyroute.search.domain.SearchRequestValidator;
import com.skyroute.search.domain.SearchResult;
import com.skyroute.search.domain.SearchStatus;
import com.skyroute.search.domain.StoredResult;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Runs a search against the active provider (WF2): the stored result first, then one reserved call whose reservation
 * is settled however the call ends. There is no retry and no circuit breaker; both arrive in phase 2.
 */
public class SearchFlights {

    private static final long NANOS_PER_MILLI = 1_000_000L;

    private final ProviderProfile profile;
    private final SearchRequestValidator validator;
    private final ProviderSearchPort provider;
    private final StoredResultsPort results;
    private final QuotaPort quota;
    private final RatesPort rates;
    private final SearchMetricsPort metrics;
    private final Clock clock;
    private final LongSupplier nanoTime;
    private final Supplier<String> ids;

    /** @param ids gives every search, and every storing of one, its own ID */
    @SuppressWarnings("java:S107") // one parameter per port; a holder object would only hide them
    public SearchFlights(
            ProviderProfile profile,
            SearchRequestValidator validator,
            ProviderSearchPort provider,
            StoredResultsPort results,
            QuotaPort quota,
            RatesPort rates,
            SearchMetricsPort metrics,
            Clock clock,
            LongSupplier nanoTime,
            Supplier<String> ids) {
        this.profile = profile;
        this.validator = validator;
        this.provider = provider;
        this.results = results;
        this.quota = quota;
        this.rates = rates;
        this.metrics = metrics;
        this.clock = clock;
        this.nanoTime = nanoTime;
        this.ids = ids;
    }

    /** What asking the provider gave, with the reservation still to be settled ({@code null} when there is none). */
    private record Attempt(ProviderRun run, Reservation reservation) {}

    /**
     * @throws com.skyroute.search.domain.InvalidRequestException if the request breaks a rule; nothing is called
     * @throws NoProviderAvailableException if the provider did not answer and was not skipped for its quota
     */
    public SearchResult search(SearchRequestValidator.Input input) {
        SearchRequest request = validator.validate(input);
        String fingerprint = new SearchKey(profile.provider(), request).fingerprint();

        long started = nanoTime.getAsLong();
        Attempt attempt = readStored(fingerprint)
                .map(stored ->
                        new Attempt(metrics.observe(profile.provider(), true, () -> ProviderRun.stored(stored)), null))
                .orElseGet(() -> askProvider(request));
        long latencyMs = (nanoTime.getAsLong() - started) / NANOS_PER_MILLI;

        ProviderRun run = attempt.run();
        boolean stored = settleAndStore(attempt, request, fingerprint);
        ProviderOutcome outcome = new ProviderOutcome(
                profile.provider(), run.status(), run.offers().size(), run.fromCache(), latencyMs);
        metrics.outcome(new OutcomeReport(outcome, run.reason(), run.leftOut()));

        SearchStatus status = SearchStatus.of(List.of(outcome.status())).orElseThrow(NoProviderAvailableException::new);
        return new SearchResult(ids.get(), status, List.of(outcome), show(run, fingerprint, request, stored));
    }

    /** Checked before the quota, so a stored result also answers when the quota is used up (BR4.1). */
    private Optional<StoredResult> readStored(String fingerprint) {
        if (!profile.stored()) {
            return Optional.empty();
        }
        try {
            Optional<StoredResult> stored = results.read(profile.provider(), fingerprint);
            metrics.cacheRead(profile.provider(), stored.isPresent() ? CacheRead.HIT : CacheRead.MISS);
            return stored;
        } catch (StoreUnavailableException e) {
            // Counts as not stored; the reservation is still tried (BR5.6). The adapter has logged the failure.
            metrics.cacheRead(profile.provider(), CacheRead.ERROR);
            return Optional.empty();
        }
    }

    private Attempt askProvider(SearchRequest request) {
        Optional<CallPlace> free = provider.takePlace();
        if (free.isEmpty()) {
            return notCalled(ProviderStatus.ERROR, OutcomeReason.TOO_MANY_CALLS);
        }
        try (CallPlace place = free.get()) {
            if (!profile.metered()) {
                return new Attempt(call(place, request, new UnmeteredCall(profile)), null);
            }
            QuotaDecision decision = quota.reserve(profile, QuotaPeriods.at(clock.instant()));
            return decision.reservation()
                    .map(reservation -> new Attempt(call(place, request, reservation), reservation))
                    .orElseGet(() -> notCalled(
                            ProviderStatus.SKIPPED_QUOTA,
                            decision.reachedLimit().reason()));
        } catch (StoreUnavailableException e) {
            // Without its counters a provider with a quota is not called (BR5.6, NFR17.2).
            return notCalled(ProviderStatus.ERROR, OutcomeReason.STORE_UNAVAILABLE);
        }
    }

    private static Attempt notCalled(ProviderStatus status, OutcomeReason reason) {
        return new Attempt(ProviderRun.notCalled(status, reason), null);
    }

    private ProviderRun call(CallPlace place, SearchRequest request, CallAuthorization authorization) {
        return metrics.observe(profile.provider(), false, () -> {
            ProviderAnswer answer = place.search(request, authorization);
            return ProviderRun.called(answer, OfferScreening.screen(answer.offers(), rates.rates()));
        });
    }

    /**
     * Both are started before either is waited for, so together they take one use of the store and not two. A failure
     * does not lose the offers (BR4.5, BR5.5); the adapters have logged and counted it.
     *
     * @return whether the search is stored, so that its links can be asked for
     */
    private boolean settleAndStore(Attempt attempt, SearchRequest request, String fingerprint) {
        ProviderRun run = attempt.run();
        CompletableFuture<Void> settled = attempt.reservation() == null
                ? CompletableFuture.completedFuture(null)
                : quota.settle(attempt.reservation(), run.callResult());
        boolean store = run.status() == ProviderStatus.OK && !run.fromCache() && profile.stored();
        CompletableFuture<Boolean> stored = store
                ? results.store(
                        profile.provider(),
                        fingerprint,
                        new StoredResult(
                                ids.get(),
                                clock.instant().plus(profile.cacheDuration()),
                                request.passengers(),
                                run.offers()))
                : CompletableFuture.completedFuture(run.fromCache());
        CompletableFuture.allOf(settled, stored).exceptionally(e -> null).join();
        return stored.exceptionally(e -> false).join();
    }

    private List<Offer> show(ProviderRun run, String fingerprint, SearchRequest request, boolean stored) {
        PriceConverter converter = new PriceConverter(rates.rates());
        return run.offers().stream()
                .map(offer -> Offer.show(offer, profile.provider(), fingerprint, request.currency(), converter, stored))
                .sorted(Offer.SHOWN_ORDER)
                .toList();
    }
}
