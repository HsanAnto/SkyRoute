package com.skyroute.search.application;

import com.skyroute.search.domain.BookingLink;
import com.skyroute.search.domain.OfferId;
import com.skyroute.search.domain.PressOutcome;
import com.skyroute.search.domain.StoredResult;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** Booking links already looked up, and the claims that let only one press look one up. */
public interface BookingLinksPort {

    /**
     * One offer of one storing of a search.
     *
     * @param storingId changes when the search is stored again, and with it every link and claim
     */
    record LinkKey(OfferId offerId, String storingId) {}

    /**
     * A stored search and what is known about the link of the asked offer.
     *
     * @param link the stored link, which may belong to an earlier storing, or {@code null}
     */
    record StoredOffer(StoredResult search, StoredLink link) {}

    /** What another press left: the link, else the claim, else neither. Each may be {@code null}. */
    record State(StoredLink link, LookupClaim claim) {}

    /**
     * The stored search of an offer with its link, in one use of the store; nothing when the search is gone.
     *
     * @throws StoreUnavailableException if the store fails or does not answer in time
     */
    Optional<StoredOffer> read(OfferId offerId);

    /**
     * Takes the lookup of one link, in one step that only one press can win.
     *
     * @param runningFor how long the claim lives when its holder never ends it
     * @return nothing when it was taken; otherwise the link or the claim that is already there
     * @throws StoreUnavailableException if the store fails or does not answer in time
     */
    Optional<State> take(LinkKey key, String holder, Duration runningFor);

    /**
     * What a waiting press sees now.
     *
     * @throws StoreUnavailableException if the store fails or does not answer in time
     */
    State follow(LinkKey key);

    /**
     * Starts ending a claim: stores the link of a lookup that answered, discards the search of a forgotten offer, and
     * otherwise tells the waiting presses how it ended. A failure is already logged and counted when the future
     * completes.
     *
     * @param link the link, only for {@code FOUND}
     * @param expiresAt when the stored search ends, and its link with it
     */
    CompletableFuture<Void> finish(
            LinkKey key, String holder, PressOutcome outcome, BookingLink link, Instant expiresAt);
}
