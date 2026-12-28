package com.skyroute.search.application;

import static com.skyroute.search.domain.TestData.RATES;
import static com.skyroute.search.domain.TestData.rawOffer;

import com.skyroute.search.domain.BookingToken;
import com.skyroute.search.domain.Passengers;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderProfile;
import com.skyroute.search.domain.ProviderStatus;
import com.skyroute.search.domain.QuotaPeriods;
import com.skyroute.search.domain.RetrySettings;
import com.skyroute.search.domain.SearchRequest;
import com.skyroute.search.domain.StoredResult;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * One provider with fake ports that write down what happens to them, in order. Time only passes in a call and in a
 * wait, by what the test says.
 */
final class FakeSite {

    static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    static final Duration BUDGET = Duration.ofSeconds(4);

    static final ProviderAnswer SIMULATED =
            ProviderAnswer.success(CallResult.SIMULATED, List.of(rawOffer("ign-001", "1000.00", "USD")));

    /** One failure that is worth a retry when it is fast. */
    static final ProviderAnswer SERVER_ERROR =
            ProviderAnswer.failure(CallResult.FAILED, ProviderStatus.ERROR, OutcomeReason.SERVER_ERROR);

    /** How a call ends: after some time, with an answer or with an error of our own code. */
    private record Reply(Duration after, ProviderAnswer answer, RuntimeException error) {}

    final List<String> events = Collections.synchronizedList(new ArrayList<>());
    final AtomicLong nanos = new AtomicLong();
    final FakeProvider provider = new FakeProvider();
    final FakeCircuit circuit = new FakeCircuit();
    final FakeResults results = new FakeResults();
    final FakeQuota quota = new FakeQuota();
    final FakeMetrics metrics = new FakeMetrics();
    final ProviderProfile profile;

    /** What happens elsewhere meanwhile. */
    Runnable duringTheWait = () -> {};

    Runnable duringTheCall = () -> {};

    private final Set<String> errorsAt = new HashSet<>();

    FakeSite(ProviderProfile profile) {
        this.profile = profile;
    }

    static ProviderProfile ignav() {
        return new ProviderProfile(Provider.IGNAV, BUDGET, Duration.ofMinutes(30), 1000, 0, null, 30, 30, 90);
    }

    static ProviderProfile serpApi() {
        return new ProviderProfile(Provider.SERPAPI, BUDGET, Duration.ofMinutes(30), null, 0, 250, 30, 30, 90);
    }

    /** Never stored and without a limit. */
    static ProviderProfile skyRouteAir() {
        return new ProviderProfile(Provider.SKYROUTE_AIR, BUDGET, null, null, 0, null, null, null, 90);
    }

    AskSite askSite() {
        int[] ids = {0};
        return new AskSite(
                profile,
                new RetrySettings(Duration.ofSeconds(2), Duration.ofMillis(200)),
                provider,
                circuit,
                results,
                quota,
                () -> RATES,
                metrics,
                Clock.fixed(NOW, ZoneOffset.UTC),
                nanos::get,
                this::sleep,
                () -> profile.provider() + "-storing-" + ++ids[0]);
    }

    /** The next call ends like this; without any reply left a call answers one simulated offer at once. */
    FakeSite reply(Duration after, ProviderAnswer answer) {
        provider.replies.add(new Reply(after, answer, null));
        return this;
    }

    FakeSite reply(ProviderAnswer answer) {
        return reply(Duration.ZERO, answer);
    }

    /** An error of our own code at a step named as its event. */
    FakeSite failAt(String event) {
        errorsAt.add(event);
        return this;
    }

    /** As the use cases that do not search see this provider. */
    Site site() {
        return new Site(profile, provider);
    }

    private void event(String event) {
        events.add(event);
        if (errorsAt.remove(event)) {
            throw new IllegalStateException("a bug at " + event);
        }
    }

    private void sleep(Duration duration) throws InterruptedException {
        event("wait " + duration.toMillis());
        nanos.addAndGet(duration.toNanos());
        duringTheWait.run();
        if (Thread.currentThread().isInterrupted()) {
            Thread.interrupted();
            throw new InterruptedException();
        }
    }

    final class FakeProvider implements ProviderSearchPort {

        final Deque<Reply> replies = new ArrayDeque<>();
        final List<CallAuthorization> authorizations = new ArrayList<>();
        final List<Duration> limits = new ArrayList<>();
        LiveCheck liveCheck;
        String liveQuestion;
        boolean full;

        @Override
        public Optional<CallPlace> takePlace() {
            event("place");
            return full ? Optional.empty() : Optional.of(new Place());
        }

        private final class Place implements CallPlace {

            @Override
            public ProviderAnswer search(SearchRequest request, CallAuthorization authorization, Duration limit) {
                authorizations.add(authorization);
                limits.add(limit);
                event("call");
                Reply reply = replies.isEmpty() ? new Reply(Duration.ZERO, SIMULATED, null) : replies.remove();
                nanos.addAndGet(reply.after().toNanos());
                duringTheCall.run();
                if (reply.error() != null) {
                    throw reply.error();
                }
                return reply.answer();
            }

            @Override
            public LinkLookup bookingLink(
                    BookingToken token, int slices, CallAuthorization authorization, Duration limit) {
                throw new AssertionError("a search never looks a link up");
            }

            @Override
            public LiveCheck liveOffer(
                    String providerOfferId, Passengers passengers, CallAuthorization authorization, Duration limit) {
                event("live check");
                authorizations.add(authorization);
                limits.add(limit);
                liveQuestion = providerOfferId + " " + passengers;
                return liveCheck;
            }

            @Override
            public void close() {
                event("place closed");
            }
        }
    }

    /** Hands out what the test wants; the real circuit has its own test. */
    final class FakeCircuit implements CircuitPort {

        boolean open;
        boolean trial;
        /** Whether a failure opens it. */
        boolean opensOnFailure;

        @Override
        public Optional<Pass> take() {
            event("pass");
            return open ? Optional.empty() : Optional.of(new FakePass(trial));
        }

        @Override
        public Optional<Pass> takeWhileClosed() {
            event("retry pass");
            return open || trial ? Optional.empty() : Optional.of(new FakePass(false));
        }

        @Override
        public boolean closed() {
            return !open && !trial;
        }

        private final class FakePass implements Pass {

            private final boolean isTrial;
            private boolean ended;

            private FakePass(boolean isTrial) {
                this.isTrial = isTrial;
            }

            @Override
            public boolean trial() {
                return isTrial;
            }

            @Override
            public void good() {
                end("good");
            }

            @Override
            public void failed() {
                end("failed");
                open |= opensOnFailure;
            }

            @Override
            public void giveBack() {
                end("given back");
            }

            private void end(String how) {
                if (!ended) {
                    ended = true;
                    events.add("circuit " + how);
                }
            }
        }
    }

    final class FakeResults implements StoredResultsPort {

        StoredResult stored;
        StoredResult lastStored;
        String readFingerprint;
        boolean down;
        boolean storeFails;
        boolean tooLarge;

        @Override
        public Optional<StoredResult> read(Provider provider, String fingerprint) {
            event("read");
            readFingerprint = fingerprint;
            if (down) {
                throw new StoreUnavailableException("down", null);
            }
            return Optional.ofNullable(stored);
        }

        @Override
        public CompletableFuture<Boolean> store(Provider provider, String fingerprint, StoredResult result) {
            event("store " + result.offers().size());
            lastStored = result;
            return storeFails
                    ? CompletableFuture.failedFuture(new StoreUnavailableException("down", null))
                    : CompletableFuture.completedFuture(!tooLarge);
        }
    }

    final class FakeQuota implements QuotaPort {

        final List<Reservation> reservations = new ArrayList<>();
        final List<Reservation> settled = new ArrayList<>();
        QuotaLimit reachedLimit;
        /** The first this many reservations are made whatever {@code reachedLimit} and {@code down} say. */
        int allowed;

        boolean down;
        boolean settleFails;

        @Override
        public QuotaDecision reserve(ProviderProfile asked, QuotaPeriods periods) {
            event("reserve");
            if (reservations.size() >= allowed) {
                if (down) {
                    throw new StoreUnavailableException("down", null);
                }
                if (reachedLimit != null) {
                    return QuotaDecision.refused(reachedLimit);
                }
            }
            Reservation reservation = new Reservation(asked.provider(), periods);
            reservations.add(reservation);
            return QuotaDecision.reserved(reservation);
        }

        @Override
        public CompletableFuture<Void> settle(Reservation reservation, CallResult result) {
            event("settle " + result);
            settled.add(reservation);
            return settleFails
                    ? CompletableFuture.failedFuture(new StoreUnavailableException("down", null))
                    : CompletableFuture.completedFuture(null);
        }
    }

    final class FakeMetrics implements SearchMetricsPort {

        final List<CacheRead> cacheReads = new ArrayList<>();
        final List<String> observed = new ArrayList<>();
        final List<OutcomeReport> reports = Collections.synchronizedList(new ArrayList<>());
        final List<Throwable> unexpected = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void cacheRead(Provider provider, CacheRead result) {
            cacheReads.add(result);
        }

        @Override
        public SiteAnswer observeSite(Provider provider, Supplier<SiteAnswer> part) {
            SiteAnswer answer = part.get();
            observed.add("part " + answer.run().status());
            return answer;
        }

        @Override
        public ProviderRun observeCall(Provider provider, int attempt, Supplier<ProviderRun> call) {
            ProviderRun run = call.get();
            observed.add("call " + attempt + " " + run.status());
            return run;
        }

        @Override
        public void unexpectedError(Provider provider, Throwable error) {
            unexpected.add(error);
        }

        @Override
        public void outcome(OutcomeReport report) {
            reports.add(report);
        }
    }
}
