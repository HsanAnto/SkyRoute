package com.skyroute.search.application;

import com.skyroute.search.application.BookingLinksPort.LinkKey;
import com.skyroute.search.application.BookingLinksPort.State;
import com.skyroute.search.application.BookingLinksPort.StoredOffer;
import com.skyroute.search.application.LinkMetricsPort.Press;
import com.skyroute.search.application.ProviderSearchPort.CallPlace;
import com.skyroute.search.domain.BookingLink;
import com.skyroute.search.domain.OfferId;
import com.skyroute.search.domain.PressOutcome;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderOffer;
import com.skyroute.search.domain.ProviderProfile;
import com.skyroute.search.domain.QuotaPeriods;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Asks for the booking link of an offer (WF2). A known link answers with no call. Otherwise exactly one press takes
 * the claim, reserves one call and makes it; the others wait for its answer. There is no retry: a new press may make a
 * new call.
 */
public class RequestBookingLink {

    /** Longer than everything a press does besides the call, so that a second call cannot start meanwhile (NFR4.7). */
    private static final Duration CLAIM_AFTER_LIMIT = Duration.ofMillis(2_500);

    /** Leaves one use of the store before the gateway stops waiting (NFR1.6). */
    private static final Duration LAST_LOOK_AFTER_LIMIT = Duration.ofMillis(800);

    private static final Duration BETWEEN_LOOKS = Duration.ofMillis(100);

    private final Map<Provider, Site> sites;
    private final BookingLinksPort links;
    private final QuotaPort quota;
    private final LinkMetricsPort metrics;
    private final Duration linkTimeout;
    private final Duration runningFor;
    private final Duration lastLook;
    private final Clock clock;
    private final LongSupplier nanoTime;
    private final Sleeper sleeper;
    private final Supplier<String> holders;

    /**
     * @param sites the active providers
     * @param linkTimeout longest time for the call; the life of a claim and the last look follow from it
     * @param holders gives every press its own name
     */
    @SuppressWarnings("java:S107") // one parameter per port; a holder object would only hide them
    public RequestBookingLink(
            Collection<Site> sites,
            BookingLinksPort links,
            QuotaPort quota,
            LinkMetricsPort metrics,
            Duration linkTimeout,
            Clock clock,
            LongSupplier nanoTime,
            Sleeper sleeper,
            Supplier<String> holders) {
        this.sites = Site.byProvider(sites);
        this.links = links;
        this.quota = quota;
        this.metrics = metrics;
        this.linkTimeout = linkTimeout;
        this.runningFor = linkTimeout.plus(CLAIM_AFTER_LIMIT);
        this.lastLook = linkTimeout.plus(LAST_LOOK_AFTER_LIMIT);
        this.clock = clock;
        this.nanoTime = nanoTime;
        this.sleeper = sleeper;
        this.holders = holders;
    }

    /**
     * @return the link, or nothing when the provider has no suitable one
     * @throws OfferNotFoundException if the text is not an offer ID of an active provider whose searches are stored
     * @throws OfferGoneException if the offer is no longer stored, or the provider no longer knows it
     * @throws ProviderPausedException if the provider reached one of its usage limits
     * @throws NoProviderAvailableException if the lookup failed or could not start
     * @throws StoreUnavailableException if the store does not answer before a call
     */
    public Optional<BookingLink> press(String offerId) {
        OfferId id = OfferId.read(offerId)
                .filter(read -> read.searchFingerprint() != null)
                .orElseThrow(OfferNotFoundException::new);
        Site site = sites.get(id.provider());
        if (site == null || !site.profile().stored()) {
            throw new OfferNotFoundException();
        }
        Press ended = metrics.measure(id.provider(), () -> run(site, id));
        return switch (ended.outcome().answer()) {
            case LINK_RESULT -> Optional.ofNullable(ended.link());
            case PROVIDER_PAUSED -> throw new ProviderPausedException();
            case OFFER_UNAVAILABLE -> throw new OfferGoneException();
            case NO_PROVIDER_AVAILABLE -> throw new NoProviderAvailableException();
            // The adapter has logged the failure with its cause.
            case SERVICE_UNAVAILABLE -> throw new StoreUnavailableException("no use of the store for a press", null);
        };
    }

    private Press run(Site site, OfferId id) {
        long started = nanoTime.getAsLong();
        try {
            return links.read(id)
                    .flatMap(stored -> stored.search()
                            .offer(id.providerOfferId())
                            .map(offer ->
                                    known(stored, offer).orElseGet(() -> claim(site, id, stored, offer, started))))
                    .orElseGet(() -> own(PressOutcome.GONE));
        } catch (StoreUnavailableException e) {
            return own(PressOutcome.STORE_DOWN);
        }
    }

    /** What can be answered without a call, checked before the quota so that it also answers when that is used up. */
    private static Optional<Press> known(StoredOffer stored, ProviderOffer offer) {
        if (offer.bookingLink() != null) {
            return Optional.of(new Press(PressOutcome.STORED, offer.bookingLink(), false));
        }
        StoredLink link = stored.link();
        if (link != null && link.storingId().equals(stored.search().storingId())) {
            return Optional.of(new Press(PressOutcome.STORED, link.link(), false));
        }
        return offer.linkOnRequest() ? Optional.empty() : Optional.of(own(PressOutcome.NONE));
    }

    private Press claim(Site site, OfferId id, StoredOffer stored, ProviderOffer offer, long started) {
        LinkKey key = new LinkKey(id, stored.search().storingId());
        String holder = holders.get();
        Optional<State> taken = links.take(key, holder, runningFor);
        if (taken.isEmpty()) {
            return lookUp(site, key, holder, offer, stored.search().expiresAt());
        }
        StoredLink link = taken.get().link();
        return link != null && link.storingId().equals(key.storingId())
                ? new Press(PressOutcome.STORED, link.link(), false)
                : follow(key, taken.get(), started);
    }

    /** The holder's part. Its claim is ended whatever happens, so that nobody waits for a press that stopped. */
    private Press lookUp(Site site, LinkKey key, String holder, ProviderOffer offer, Instant expiresAt) {
        Attempt attempt = new Attempt(own(PressOutcome.FAILED), null, null);
        try {
            attempt = attempt(site, offer);
        } finally {
            end(attempt, key, holder, expiresAt);
        }
        return attempt.press();
    }

    /** What the holder got, with the reservation still to be settled ({@code null} when there is none). */
    private record Attempt(Press press, Reservation reservation, CallResult callResult) {

        private static Attempt notCalled(PressOutcome outcome) {
            return new Attempt(own(outcome), null, null);
        }

        private static Attempt called(LinkLookup lookup, Reservation reservation) {
            return new Attempt(new Press(lookup.outcome(), lookup.link(), false), reservation, lookup.callResult());
        }
    }

    private Attempt attempt(Site site, ProviderOffer offer) {
        ProviderProfile profile = site.profile();
        Optional<CallPlace> free = site.port().takePlace();
        if (free.isEmpty()) {
            return Attempt.notCalled(PressOutcome.NO_PLACE);
        }
        try (CallPlace place = free.get()) {
            if (!profile.metered()) {
                return Attempt.called(call(place, offer, new UnmeteredCall(profile)), null);
            }
            return quota.reserve(profile, QuotaPeriods.at(clock.instant()))
                    .reservation()
                    .map(reservation -> Attempt.called(call(place, offer, reservation), reservation))
                    .orElseGet(() -> Attempt.notCalled(PressOutcome.PAUSED));
        } catch (StoreUnavailableException e) {
            // Without its counters a provider with a quota is not called (NFR17.4).
            return Attempt.notCalled(PressOutcome.STORE_DOWN);
        }
    }

    private LinkLookup call(CallPlace place, ProviderOffer offer, CallAuthorization authorization) {
        return place.bookingLink(offer.bookingToken(), offer.slices().size(), authorization, linkTimeout);
    }

    /**
     * Both are started before either is waited for, so together they take one use of the store. A failure does not
     * change the answer: the adapters have logged and counted it, a call that was not settled stays counted, and the
     * claim ends by itself.
     */
    private void end(Attempt attempt, LinkKey key, String holder, Instant expiresAt) {
        CompletableFuture<Void> settled = attempt.reservation() == null
                ? CompletableFuture.completedFuture(null)
                : quota.settle(attempt.reservation(), attempt.callResult());
        CompletableFuture<Void> finished = links.finish(
                key, holder, attempt.press().outcome(), attempt.press().link(), expiresAt);
        CompletableFuture.allOf(settled, finished).exceptionally(e -> null).join();
    }

    /** The part of a press that found another one: it calls nobody and gives that press's answer. */
    private Press follow(LinkKey key, State first, long started) {
        State state = first;
        try {
            while (state.claim() != null && state.claim().running()) {
                Duration left = lastLook.minusNanos(nanoTime.getAsLong() - started);
                if (!left.isPositive()) {
                    return followed(PressOutcome.FAILED, null);
                }
                sleeper.sleep(left.compareTo(BETWEEN_LOOKS) < 0 ? left : BETWEEN_LOOKS);
                state = links.follow(key);
            }
        } catch (StoreUnavailableException e) {
            return followed(PressOutcome.STORE_DOWN, null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return followed(PressOutcome.FAILED, null);
        }
        return ended(state, key.storingId());
    }

    private static Press ended(State state, String storingId) {
        StoredLink link = state.link();
        if (link != null && link.storingId().equals(storingId)) {
            return followed(link.link() == null ? PressOutcome.NONE : PressOutcome.FOUND, link.link());
        }
        // A claim that is gone without a link: its holder stopped, or could not store what it found.
        LookupClaim claim = state.claim();
        return followed(
                claim == null ? PressOutcome.FAILED : PressOutcome.ofEndedClaim(claim.state(), claim.answer()), null);
    }

    private static Press own(PressOutcome outcome) {
        return new Press(outcome, null, false);
    }

    private static Press followed(PressOutcome outcome, BookingLink link) {
        return new Press(outcome, link, true);
    }
}
