package com.skyroute.search.adapters.out.redis;

import com.skyroute.search.domain.BookingLink;
import com.skyroute.search.domain.BookingToken;
import com.skyroute.search.domain.BookingType;
import com.skyroute.search.domain.Money;
import com.skyroute.search.domain.Passengers;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderOffer;
import com.skyroute.search.domain.Slice;
import com.skyroute.search.domain.StoredResult;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The stored form of a search under {@code search:v2:{provider}:{fingerprint}}: the 36 characters of its
 * {@code storingId}, then JSON. The ID comes first so that the scripts of the booking links can compare it without
 * reading up to 1 MB.
 */
final class StoredSearchFormat {

    /** Raised whenever the form changes. It is also in the key, so that older entries are never read. */
    static final int VERSION = 2;

    /** Length of the {@code storingId}, a UUID, at the start of a stored search and of a stored link. */
    static final int STORING_ID_LENGTH = 36;

    private static final Logger log = LoggerFactory.getLogger(StoredSearchFormat.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private StoredSearchFormat() {}

    record Entry(int formatVersion, Instant expiresAt, Passengers passengers, List<EntryOffer> offers) {}

    record EntryOffer(
            String providerOfferId,
            EntryPrice price,
            BookingType bookingType,
            String bookingLink,
            String bookingToken,
            List<Slice> slices) {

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
                    offer.bookingToken() == null ? null : offer.bookingToken().value(),
                    offer.slices());
        }

        ProviderOffer toOffer() {
            return new ProviderOffer(
                    providerOfferId,
                    Money.of(price.amount(), price.currency()),
                    bookingType,
                    bookingLink == null ? null : new BookingLink(bookingLink),
                    bookingToken == null ? null : new BookingToken(bookingToken),
                    slices);
        }
    }

    /** The amount is text, so that no reader turns it into a floating-point number. */
    record EntryPrice(String amount, String currency) {}

    static byte[] key(Provider provider, String searchFingerprint) {
        return ("search:v" + VERSION + ":" + provider.name() + ":" + searchFingerprint)
                .getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Stops as soon as the value is too long, so that a large result does not take its memory twice.
     *
     * @return nothing when the value would be longer than {@code maxBytes}
     */
    static Optional<byte[]> write(StoredResult result, int maxBytes) {
        Limited value = new Limited(maxBytes);
        try {
            value.write(checked(result.storingId()).getBytes(StandardCharsets.US_ASCII));
            JSON.writeValue(
                    value,
                    new Entry(
                            VERSION,
                            result.expiresAt(),
                            result.passengers(),
                            result.offers().stream().map(EntryOffer::of).toList()));
            return Optional.of(value.toByteArray());
        } catch (TooLongException | JacksonException e) {
            // The writer may have put our exception into one of its own.
            if (value.full) {
                return Optional.empty();
            }
            throw e;
        }
    }

    private static final class TooLongException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private TooLongException() {
            super("over the limit", null, false, false);
        }
    }

    /** Refuses the first byte over its limit. */
    private static final class Limited extends ByteArrayOutputStream {

        private final int maxBytes;
        private boolean full;

        private Limited(int maxBytes) {
            this.maxBytes = maxBytes;
        }

        @Override
        public synchronized void write(int value) {
            check(1);
            super.write(value);
        }

        @Override
        public synchronized void write(byte[] bytes, int offset, int length) {
            check(length);
            super.write(bytes, offset, length);
        }

        @Override
        public void write(byte[] bytes) {
            write(bytes, 0, bytes.length);
        }

        private void check(int length) {
            if (count + length > maxBytes) {
                full = true;
                throw new TooLongException();
            }
        }
    }

    /** An entry that cannot be read, or has another version, counts as absent and is replaced by the next search. */
    static Optional<StoredResult> read(byte[] value) {
        if (value == null) {
            return Optional.empty();
        }
        try {
            Entry entry = JSON.readValue(json(value), Entry.class);
            if (entry == null
                    || entry.formatVersion() != VERSION
                    || entry.expiresAt() == null
                    || entry.passengers() == null
                    || entry.offers() == null
                    || entry.offers().contains(null)) {
                log.warn("stored result ignored: incomplete or of another format version");
                return Optional.empty();
            }
            return Optional.of(new StoredResult(
                    storingId(value),
                    entry.expiresAt(),
                    entry.passengers(),
                    entry.offers().stream().map(EntryOffer::toOffer).toList()));
        } catch (JacksonException | IllegalArgumentException e) {
            log.warn("stored result ignored: not readable ({})", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    static byte[] withStoringId(String storingId, byte[] json) {
        byte[] value = new byte[STORING_ID_LENGTH + json.length];
        System.arraycopy(checked(storingId).getBytes(StandardCharsets.US_ASCII), 0, value, 0, STORING_ID_LENGTH);
        System.arraycopy(json, 0, value, STORING_ID_LENGTH, json.length);
        return value;
    }

    private static String checked(String storingId) {
        if (storingId.length() != STORING_ID_LENGTH) {
            throw new IllegalArgumentException("a storing ID has 36 characters");
        }
        return storingId;
    }

    /** The first 36 characters. */
    static String storingId(byte[] value) {
        return new String(value, 0, STORING_ID_LENGTH, StandardCharsets.US_ASCII);
    }

    /** What follows the storing ID; a value without room for one is not one of ours. */
    static String json(byte[] value) {
        if (value.length <= STORING_ID_LENGTH) {
            throw new IllegalArgumentException("too short");
        }
        return new String(value, STORING_ID_LENGTH, value.length - STORING_ID_LENGTH, StandardCharsets.UTF_8);
    }
}
