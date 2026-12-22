package com.skyroute.search.adapters.out.redis;

import com.skyroute.search.adapters.out.redis.RedisAccess.Operation;
import com.skyroute.search.application.StoredResultsPort;
import com.skyroute.search.domain.BookingLink;
import com.skyroute.search.domain.BookingType;
import com.skyroute.search.domain.Money;
import com.skyroute.search.domain.Passengers;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderOffer;
import com.skyroute.search.domain.Slice;
import com.skyroute.search.domain.StoredResult;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.SetCondition;
import org.springframework.data.redis.core.types.Expiration;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stored results as JSON under {@code search:v1:{provider}:{fingerprint}} (BR4.1 to BR4.5). The value and its expiry
 * are written by one command, so no entry can stay without an expiry.
 */
public class RedisStoredResultsAdapter implements StoredResultsPort {

    static final int FORMAT_VERSION = 1;
    static final int MAX_BYTES = 1024 * 1024;

    private static final Logger log = LoggerFactory.getLogger(RedisStoredResultsAdapter.class);

    private final RedisAccess redis;
    private final JsonMapper json = JsonMapper.builder().build();

    public RedisStoredResultsAdapter(RedisAccess redis) {
        this.redis = redis;
    }

    /** The stored form. It changes only together with {@link #FORMAT_VERSION}. */
    record Entry(int formatVersion, Passengers passengers, List<EntryOffer> offers) {}

    record EntryOffer(
            String providerOfferId, EntryPrice price, BookingType bookingType, String bookingLink, List<Slice> slices) {

        EntryOffer {
            if (price == null) {
                throw new IllegalArgumentException("price is missing");
            }
        }

        static EntryOffer of(ProviderOffer offer) {
            return new EntryOffer(
                    offer.providerOfferId(),
                    new EntryPrice(offer.price().amountAsString(), offer.price().currency()),
                    offer.bookingType(),
                    offer.bookingLink() == null ? null : offer.bookingLink().value(),
                    offer.slices());
        }

        ProviderOffer toOffer() {
            return new ProviderOffer(
                    providerOfferId,
                    Money.of(price.amount(), price.currency()),
                    bookingType,
                    bookingLink == null ? null : new BookingLink(bookingLink),
                    slices);
        }
    }

    /** The amount is text, so that no reader turns it into a floating-point number. */
    record EntryPrice(String amount, String currency) {}

    @Override
    public Optional<StoredResult> read(Provider provider, String searchFingerprint) {
        byte[] key = key(provider, searchFingerprint);
        byte[] value = redis.use(
                Operation.READ, connection -> connection.stringCommands().get(key));
        return value == null ? Optional.empty() : parse(value);
    }

    @Override
    public CompletableFuture<Void> store(
            Provider provider, String searchFingerprint, StoredResult result, Duration duration) {
        byte[] value = json.writeValueAsBytes(new Entry(
                FORMAT_VERSION,
                result.passengers(),
                result.offers().stream().map(EntryOffer::of).toList()));
        if (value.length > MAX_BYTES) {
            redis.countFailure(Operation.STORE);
            log.warn("result of {} not stored: {} bytes is over the limit of 1 MB", provider, value.length);
            return CompletableFuture.completedFuture(null);
        }
        byte[] key = key(provider, searchFingerprint);
        return redis.start(
                Operation.STORE,
                connection ->
                        connection.stringCommands().set(key, value, SetCondition.upsert(), Expiration.from(duration)));
    }

    /** An entry that cannot be read, or has another version, counts as absent and is replaced by the next search. */
    private Optional<StoredResult> parse(byte[] value) {
        try {
            Entry entry = json.readValue(value, Entry.class);
            if (entry == null
                    || entry.formatVersion() != FORMAT_VERSION
                    || entry.passengers() == null
                    || entry.offers() == null
                    || entry.offers().contains(null)) {
                log.warn("stored result ignored: incomplete or of another format version");
                return Optional.empty();
            }
            return Optional.of(new StoredResult(
                    entry.passengers(),
                    entry.offers().stream().map(EntryOffer::toOffer).toList()));
        } catch (JacksonException | IllegalArgumentException e) {
            log.warn("stored result ignored: not readable ({})", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private static byte[] key(Provider provider, String searchFingerprint) {
        return ("search:v" + FORMAT_VERSION + ":" + provider.name() + ":" + searchFingerprint)
                .getBytes(StandardCharsets.UTF_8);
    }
}
