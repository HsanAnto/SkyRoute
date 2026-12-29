package com.skyroute.search.application;

import com.skyroute.search.application.CircuitPort.Pass;
import com.skyroute.search.application.ProviderSearchPort.CallPlace;
import com.skyroute.search.domain.OfferScreening;
import com.skyroute.search.domain.ProviderProfile;
import com.skyroute.search.domain.ProviderStatus;
import com.skyroute.search.domain.QuotaPeriods;
import com.skyroute.search.domain.RetrySettings;
import com.skyroute.search.domain.SearchKey;
import com.skyroute.search.domain.SearchRequest;
import com.skyroute.search.domain.StoredResult;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Asks one provider for one search (WF2): the stored result, then the circuit, a place and a reservation, then the
 * call, and after a fast failure one more. What was taken is given back when a later step refuses, and every
 * reservation is settled once, however its call ends.
 */
public class AskSite {

    private static final long NANOS_PER_MILLI = 1_000_000L;

    private final ProviderProfile profile;
    private final RetrySettings retry;
    private final ProviderSearchPort provider;
    private final CircuitPort circuit;
    private final StoredResultsPort results;
    private final QuotaPort quota;
    private final RatesPort rates;
    private final SearchMetricsPort metrics;
    private final Clock clock;
    private final LongSupplier nanoTime;
    private final Sleeper sleeper;
    private final Supplier<String> storingIds;

    /** @param storingIds gives every storing of a search its own ID */
    @SuppressWarnings("java:S107") // one parameter per port; a holder object would only hide them
    public AskSite(
            ProviderProfile profile,
            RetrySettings retry,
            ProviderSearchPort provider,
            CircuitPort circuit,
            StoredResultsPort results,
            QuotaPort quota,
            RatesPort rates,
            SearchMetricsPort metrics,
            Clock clock,
            LongSupplier nanoTime,
            Sleeper sleeper,
            Supplier<String> storingIds) {
        this.profile = profile;
        this.retry = retry;
        this.provider = provider;
        this.circuit = circuit;
        this.results = results;
        this.quota = quota;
        this.rates = rates;
        this.metrics = metrics;
        this.clock = clock;
        this.nanoTime = nanoTime;
        this.sleeper = sleeper;
        this.storingIds = storingIds;
    }

    ProviderProfile profile() {
        return profile;
    }

    /**
     * Starts this part without waiting for it. The future always gives an answer: an error of any kind is an answer of
     * this provider and never reaches the others (BR1.1).
     *
     * @param started when the search started, from the same clock as this part
     */
    CompletableFuture<SiteAnswer> start(SearchRequest request, long started, Executor executor) {
        AtomicInteger calls = new AtomicInteger(); // known also when an error ends the part
        return CompletableFuture.supplyAsync(
                        () -> metrics.observeSite(profile.provider(), () -> ask(request, started, calls)), executor)
                .exceptionally(failure -> {
                    metrics.unexpectedError(
                            profile.provider(), failure.getCause() == null ? failure : failure.getCause());
                    return new SiteAnswer(
                            profile.provider(),
                            ProviderRun.notCalled(ProviderStatus.ERROR, OutcomeReason.UNEXPECTED),
                            calls.get(),
                            null,
                            false,
                            millisSince(started));
                });
    }

    private SiteAnswer ask(SearchRequest request, long started, AtomicInteger calls) {
        String fingerprint = profile.stored() ? new SearchKey(profile.provider(), request).fingerprint() : null;
        Optional<StoredResult> stored = readStored(fingerprint);
        if (stored.isPresent()) {
            return new SiteAnswer(
                    profile.provider(), ProviderRun.stored(stored.get()), 0, fingerprint, true, millisSince(started));
        }
        Call last = askProvider(request, calls);
        long latencyMs = millisSince(started);
        boolean storedNow = settleAndStore(last, request, fingerprint);
        return new SiteAnswer(profile.provider(), last.run(), calls.get(), fingerprint, storedNow, latencyMs);
    }

    private long millisSince(long started) {
        return (nanoTime.getAsLong() - started) / NANOS_PER_MILLI;
    }

    /** Checked first, so a stored result also answers with an open circuit or a used-up allowance (BR2.2). */
    private Optional<StoredResult> readStored(String fingerprint) {
        if (fingerprint == null) {
            return Optional.empty();
        }
        try {
            Optional<StoredResult> stored = results.read(profile.provider(), fingerprint);
            metrics.cacheRead(profile.provider(), stored.isPresent() ? CacheRead.HIT : CacheRead.MISS);
            return stored;
        } catch (StoreUnavailableException e) {
            // Counts as not stored; the reservation is still tried (BR3.3). The adapter has logged the failure.
            metrics.cacheRead(profile.provider(), CacheRead.ERROR);
            return Optional.empty();
        }
    }

    /** How one call ended, or why there was none; its reservation may still be open. */
    private record Call(ProviderRun run, Permission permission) {}

    private static Call notCalled(ProviderStatus status, OutcomeReason reason) {
        return new Call(ProviderRun.notCalled(status, reason), null);
    }

    private Call askProvider(SearchRequest request, AtomicInteger calls) {
        Optional<Pass> given = circuit.take();
        if (given.isEmpty()) {
            return notCalled(ProviderStatus.CIRCUIT_OPEN, OutcomeReason.CIRCUIT_OPEN);
        }
        Pass pass = given.get();
        try {
            Optional<CallPlace> free = provider.takePlace();
            if (free.isEmpty()) {
                return notCalled(ProviderStatus.ERROR, OutcomeReason.TOO_MANY_CALLS);
            }
            try (CallPlace place = free.get()) {
                return callOnceOrTwice(place, pass, request, calls);
            }
        } finally {
            pass.giveBack(); // changes nothing when the call has ended it
        }
    }

    private Call callOnceOrTwice(CallPlace place, Pass pass, SearchRequest request, AtomicInteger calls) {
        Permission permission = askPermission();
        if (permission.refusal() != null) {
            return new Call(permission.refusal(), null);
        }
        long firstCall = nanoTime.getAsLong();
        long end = firstCall + profile.timeBudget().toNanos();
        Call first = call(place, pass, request, permission, end, calls);
        boolean fast = nanoTime.getAsLong() - firstCall <= retry.window().toNanos();
        OutcomeReason reason = first.run().reason();
        if (reason == null || !reason.repeatedWhenFast() || !fast || pass.trial() || !circuit.closed()) {
            return first;
        }
        return waitAfter(first) ? callAgain(place, request, end, calls).orElse(first) : first;
    }

    /**
     * Settles the first call and waits, both at the same time.
     *
     * @return false when the search was stopped meanwhile
     */
    private boolean waitAfter(Call first) {
        CompletableFuture<Void> settled = first.permission().settle(first.run().callResult());
        try {
            sleeper.sleep(retry.pause());
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            settled.join();
        }
    }

    /** The second and last call; nothing when the circuit, the allowance or the time does not allow it. */
    private Optional<Call> callAgain(CallPlace place, SearchRequest request, long end, AtomicInteger calls) {
        Optional<Pass> given = circuit.takeWhileClosed();
        if (given.isEmpty()) {
            return Optional.empty();
        }
        Pass pass = given.get();
        try {
            Permission permission = askPermission();
            if (permission.refusal() != null) {
                return Optional.empty();
            }
            if (end - nanoTime.getAsLong() <= 0) {
                permission.settle(CallResult.NEVER_SENT).join();
                return Optional.empty();
            }
            return Optional.of(call(place, pass, request, permission, end, calls));
        } finally {
            pass.giveBack();
        }
    }

    private Call call(
            CallPlace place, Pass pass, SearchRequest request, Permission permission, long end, AtomicInteger calls) {
        boolean ended = false;
        try {
            ProviderRun run = metrics.observeCall(profile.provider(), calls.incrementAndGet(), () -> {
                Duration left = Duration.ofNanos(end - nanoTime.getAsLong());
                ProviderAnswer answer = place.search(request, permission.authorization(), left);
                return ProviderRun.called(
                        answer, OfferScreening.screen(profile.provider(), answer.offers(), rates.rates()));
            });
            tell(pass, run);
            ended = true;
            return new Call(run, permission);
        } finally {
            if (!ended) {
                // An error of this service: nobody can say whether the call was sent, so it stays counted.
                permission.settle(CallResult.UNCERTAIN).join();
            }
        }
    }

    /** As soon as the call ends, so that a retry already knows about it (BR2.4). */
    private static void tell(Pass pass, ProviderRun run) {
        if (run.status() == ProviderStatus.OK) {
            pass.good();
        } else if (run.reason().countsForTheCircuit()) {
            pass.failed();
        } else {
            pass.giveBack();
        }
    }

    private Permission askPermission() {
        if (!profile.metered()) {
            return new Permission(new UnmeteredCall(profile), null, null);
        }
        try {
            QuotaDecision decision = quota.reserve(profile, QuotaPeriods.at(clock.instant()));
            return decision.reservation()
                    .map(reservation -> new Permission(reservation, reservation, null))
                    .orElseGet(() -> refused(
                            ProviderStatus.SKIPPED_QUOTA,
                            decision.reachedLimit().reason()));
        } catch (StoreUnavailableException e) {
            // Without its counters a provider with a limit is not called (BR3.3).
            return refused(ProviderStatus.ERROR, OutcomeReason.STORE_UNAVAILABLE);
        }
    }

    private Permission refused(ProviderStatus status, OutcomeReason reason) {
        return new Permission(null, null, ProviderRun.notCalled(status, reason));
    }

    /** The permission for one call, or why there is none. It settles its reservation once; later tries do nothing. */
    private final class Permission {

        private final CallAuthorization authorization;
        private final ProviderRun refusal;
        private Reservation open;

        private Permission(CallAuthorization authorization, Reservation open, ProviderRun refusal) {
            this.authorization = authorization;
            this.open = open;
            this.refusal = refusal;
        }

        private CallAuthorization authorization() {
            return authorization;
        }

        private ProviderRun refusal() {
            return refusal;
        }

        /** The future never fails: the adapter has logged a failure, and the call then stays counted. */
        private CompletableFuture<Void> settle(CallResult result) {
            Reservation reservation = open;
            open = null;
            return reservation == null
                    ? CompletableFuture.completedFuture(null)
                    : quota.settle(reservation, result).exceptionally(e -> null);
        }
    }

    /**
     * Both are started before either is waited for, so together they take one use of the store and not two. A failure
     * does not lose the offers; the adapters have logged and counted it.
     *
     * @return whether the search is stored, so that its links can be asked for
     */
    private boolean settleAndStore(Call last, SearchRequest request, String fingerprint) {
        ProviderRun run = last.run();
        CompletableFuture<Void> settled = last.permission() == null
                ? CompletableFuture.completedFuture(null)
                : last.permission().settle(run.callResult());
        if (run.status() != ProviderStatus.OK || fingerprint == null) {
            settled.join();
            return false;
        }
        StoredResult result = new StoredResult(
                storingIds.get(), clock.instant().plus(profile.cacheDuration()), request.passengers(), run.offers());
        boolean stored = results.store(profile.provider(), fingerprint, result)
                .exceptionally(e -> false)
                .join();
        settled.join();
        return stored;
    }
}
