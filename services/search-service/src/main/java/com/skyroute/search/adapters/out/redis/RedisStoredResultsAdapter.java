package com.skyroute.search.adapters.out.redis;

import com.skyroute.search.adapters.out.redis.RedisAccess.Operation;
import com.skyroute.search.application.StoredResultsPort;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.StoredResult;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.SetCondition;
import org.springframework.data.redis.core.types.Expiration;

/**
 * Stored results in the form of {@link StoredSearchFormat} (BR4.1 to BR4.5). The value and its expiry are written by
 * one command, so no entry can stay without an expiry.
 */
public class RedisStoredResultsAdapter implements StoredResultsPort {

    static final int MAX_BYTES = 1024 * 1024;

    private static final Logger log = LoggerFactory.getLogger(RedisStoredResultsAdapter.class);

    private final RedisAccess redis;

    public RedisStoredResultsAdapter(RedisAccess redis) {
        this.redis = redis;
    }

    @Override
    public Optional<StoredResult> read(Provider provider, String searchFingerprint) {
        byte[] key = StoredSearchFormat.key(provider, searchFingerprint);
        return StoredSearchFormat.read(redis.use(
                Operation.READ, connection -> connection.stringCommands().get(key)));
    }

    @Override
    public CompletableFuture<Boolean> store(Provider provider, String searchFingerprint, StoredResult result) {
        byte[] value = StoredSearchFormat.write(result);
        if (value.length > MAX_BYTES) {
            redis.countFailure(Operation.STORE);
            log.warn("result of {} not stored: {} bytes is over the limit of 1 MB", provider, value.length);
            return CompletableFuture.completedFuture(false);
        }
        byte[] key = StoredSearchFormat.key(provider, searchFingerprint);
        Expiration end = Expiration.unixTimestamp(result.expiresAt().toEpochMilli(), TimeUnit.MILLISECONDS);
        return redis.start(
                        Operation.STORE,
                        connection -> connection.stringCommands().set(key, value, SetCondition.upsert(), end))
                .thenApply(done -> true);
    }
}
