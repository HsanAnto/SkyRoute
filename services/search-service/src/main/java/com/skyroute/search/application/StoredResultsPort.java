package com.skyroute.search.application;

import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.StoredResult;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** Provider results kept for a while. Every use of the store ends within its own limit. */
public interface StoredResultsPort {

    /**
     * The result stored for a search; nothing when it is absent, expired or not readable.
     *
     * @throws StoreUnavailableException if the store fails or does not answer in time
     */
    Optional<StoredResult> read(Provider provider, String searchFingerprint);

    /**
     * Starts storing a result until its {@code expiresAt}. The future says whether it was stored: a result that is too
     * large is not. A failure is already logged and counted when the future completes.
     */
    CompletableFuture<Boolean> store(Provider provider, String searchFingerprint, StoredResult result);
}
