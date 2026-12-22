package com.skyroute.search.adapters.out.redis;

import static com.skyroute.search.adapters.out.redis.RedisScript.bytes;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.skyroute.search.adapters.out.redis.RedisAccess.Operation;
import com.skyroute.search.application.BookingLinksPort;
import com.skyroute.search.application.LookupClaim;
import com.skyroute.search.application.StoredLink;
import com.skyroute.search.domain.BookingLink;
import com.skyroute.search.domain.ClaimState;
import com.skyroute.search.domain.OfferId;
import com.skyroute.search.domain.PressOutcome;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.ReturnType;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Booking links under {@code search:link:v1:{provider}:{fingerprint}:{offer hash}} and the claims that let one press
 * look one up under {@code search:claim:v1:{provider}:{storingId}:{offer hash}}. The offer hash is the SHA-256 of the
 * provider's offer ID, so no key contains that ID (NFR9.10).
 *
 * <p>Every entry has an expiry from the command that writes it, and all of them begin with {@code search:}, so the
 * command that clears the stored searches clears them too.
 */
public class RedisBookingLinksAdapter implements BookingLinksPort {

    /** Long enough for every press that was waiting to see how the lookup ended; then a new press may try again. */
    private static final Duration ENDED_FOR = Duration.ofSeconds(5);

    private static final String NOTHING = "";

    private static final Logger log = LoggerFactory.getLogger(RedisBookingLinksAdapter.class);

    private final RedisAccess redis;
    private final RedisScript takeClaim = new RedisScript("/redis/take-claim.lua");
    private final RedisScript finishClaim = new RedisScript("/redis/finish-claim.lua");
    private final JsonMapper json = JsonMapper.builder().build();

    public RedisBookingLinksAdapter(RedisAccess redis) {
        this.redis = redis;
    }

    /** The stored form of a link, after the 36 characters of its {@code storingId}. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record LinkEntry(Boolean available, String bookingLink) {}

    /** The stored form of a claim; {@code problem} only when the lookup did not start. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ClaimEntry(ClaimState state, String holder, PressOutcome.Answer problem) {}

    @Override
    public Optional<StoredOffer> read(OfferId offerId) {
        byte[] search = searchKey(offerId);
        byte[] link = linkKey(offerId);
        List<byte[]> values = redis.use(
                Operation.READ, connection -> connection.stringCommands().mGet(search, link));
        return StoredSearchFormat.read(values.get(0)).map(found -> new StoredOffer(found, link(values.get(1))));
    }

    @Override
    public Optional<State> take(LinkKey key, String holder, Duration runningFor) {
        List<byte[]> keys = List.of(linkKey(key.offerId()), claimKey(key));
        List<byte[]> arguments = List.of(
                bytes(key.storingId()),
                json.writeValueAsBytes(new ClaimEntry(ClaimState.RUNNING, holder, null)),
                bytes(Long.toString(runningFor.toMillis())));
        List<byte[]> there =
                redis.use(Operation.CLAIM, connection -> takeClaim.run(connection, ReturnType.MULTI, keys, arguments));
        return there.isEmpty() ? Optional.empty() : Optional.of(state(there));
    }

    @Override
    public State follow(LinkKey key) {
        byte[] link = linkKey(key.offerId());
        byte[] claim = claimKey(key);
        return state(redis.use(
                Operation.FOLLOW, connection -> connection.stringCommands().mGet(link, claim)));
    }

    @Override
    public CompletableFuture<Void> finish(
            LinkKey key, String holder, PressOutcome outcome, BookingLink link, Instant expiresAt) {
        boolean answered = outcome.answer() == PressOutcome.Answer.LINK_RESULT;
        byte[] storedLink = answered
                ? StoredSearchFormat.withStoringId(
                        key.storingId(),
                        json.writeValueAsBytes(new LinkEntry(link != null, link == null ? null : link.value())))
                : bytes(NOTHING);
        byte[] ended = outcome.claimState()
                .map(state -> json.writeValueAsBytes(
                        new ClaimEntry(state, holder, state == ClaimState.NOT_STARTED ? outcome.answer() : null)))
                .orElseGet(() -> bytes(NOTHING));
        List<byte[]> keys = List.of(searchKey(key.offerId()), linkKey(key.offerId()), claimKey(key));
        List<byte[]> arguments = List.of(
                bytes(key.storingId()),
                bytes(holder),
                storedLink,
                bytes(Long.toString(expiresAt.toEpochMilli())),
                ended,
                bytes(Long.toString(ENDED_FOR.toMillis())),
                bytes(outcome == PressOutcome.GONE ? "1" : "0"));
        return redis.start(
                        Operation.FINISH, connection -> finishClaim.run(connection, ReturnType.VALUE, keys, arguments))
                .whenComplete((done, failure) -> {
                    if (failure != null) {
                        log.atWarn()
                                .addKeyValue("provider", key.offerId().provider())
                                .log("booking link lookup not ended in Redis; its claim ends by itself");
                    }
                });
    }

    private State state(List<byte[]> linkAndClaim) {
        return new State(link(linkAndClaim.get(0)), claim(linkAndClaim.get(1)));
    }

    /** A link that cannot be read counts as absent. It is checked again, although this service wrote it. */
    private StoredLink link(byte[] value) {
        if (isAbsent(value)) {
            return null;
        }
        try {
            LinkEntry entry = json.readValue(StoredSearchFormat.json(value), LinkEntry.class);
            if (entry != null && entry.available() != null) {
                return new StoredLink(
                        StoredSearchFormat.storingId(value),
                        entry.available() ? new BookingLink(entry.bookingLink()) : null);
            }
        } catch (JacksonException | IllegalArgumentException e) {
            log.debug("stored link not readable: {}", e.getClass().getSimpleName());
        }
        log.warn("stored link ignored: not readable");
        return null;
    }

    private LookupClaim claim(byte[] value) {
        if (isAbsent(value)) {
            return null;
        }
        try {
            ClaimEntry entry = json.readValue(value, ClaimEntry.class);
            if (entry != null && entry.holder() != null && entry.state() != null) {
                return new LookupClaim(entry.holder(), entry.state(), entry.problem());
            }
        } catch (JacksonException e) {
            log.debug("claim not readable: {}", e.getClass().getSimpleName());
        }
        log.warn("claim ignored: not readable");
        return null;
    }

    /** A script answers an empty text where a command answers nothing. */
    private static boolean isAbsent(byte[] value) {
        return value == null || value.length == 0;
    }

    private static byte[] searchKey(OfferId offerId) {
        return StoredSearchFormat.key(offerId.provider(), offerId.searchFingerprint());
    }

    private static byte[] linkKey(OfferId offerId) {
        return bytes("search:link:v1:" + offerId.provider().name() + ":" + offerId.searchFingerprint() + ":"
                + hash(offerId.providerOfferId()));
    }

    private static byte[] claimKey(LinkKey key) {
        return bytes("search:claim:v1:" + key.offerId().provider().name() + ":" + key.storingId() + ":"
                + hash(key.offerId().providerOfferId()));
    }

    private static String hash(String providerOfferId) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(sha256.digest(providerOfferId.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("every Java platform has SHA-256", e);
        }
    }
}
