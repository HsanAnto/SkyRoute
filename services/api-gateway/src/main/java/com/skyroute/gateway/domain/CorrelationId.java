package com.skyroute.gateway.domain;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The identifier that ties one user action to every hop, log line and span (FR16.1, C8).
 *
 * <p>Rules (BR2.2, security-design.md):
 *
 * <ul>
 *   <li>missing: a new lowercase UUID v4;
 *   <li>a well-formed UUID in any case (36 characters, 8-4-4-4-12 hexadecimal): kept as the same UUID value,
 *       normalized to lowercase;
 *   <li>anything else (wrong length, non-hex, control characters, over 36 characters): replaced by a new lowercase
 *       UUID. The rejected input is never stored, so it cannot be logged, traced or echoed.
 * </ul>
 *
 * <p>The length is checked before the pattern, so oversized input is rejected without being scanned or copied.
 */
public final class CorrelationId {

    private static final int UUID_LENGTH = 36;
    private static final Pattern UUID_PATTERN =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private final String value;
    private final boolean replaced;

    private CorrelationId(String value, boolean replaced) {
        this.value = value;
        this.replaced = replaced;
    }

    /**
     * Applies the gateway rules to the raw {@code X-Correlation-Id} header value.
     *
     * @param header the raw header value, possibly {@code null}
     * @return the kept (normalized) or a new correlation ID; never {@code null}
     */
    public static CorrelationId fromHeader(String header) {
        if (isWellFormed(header)) {
            return new CorrelationId(header.toLowerCase(Locale.ROOT), false);
        }
        return newId();
    }

    /** A new random lowercase UUID v4. */
    public static CorrelationId newId() {
        return new CorrelationId(UUID.randomUUID().toString(), true);
    }

    /**
     * Wraps a value already known to be well formed, for example one read back from the exchange.
     *
     * @throws IllegalArgumentException if the value is not a well-formed UUID
     */
    public static CorrelationId ofValid(String value) {
        if (!isWellFormed(value)) {
            throw new IllegalArgumentException("not a well-formed UUID");
        }
        return new CorrelationId(value.toLowerCase(Locale.ROOT), false);
    }

    private static boolean isWellFormed(String candidate) {
        return candidate != null
                && candidate.length() == UUID_LENGTH
                && UUID_PATTERN.matcher(candidate).matches();
    }

    /** The lowercase canonical UUID. */
    public String value() {
        return value;
    }

    /** Whether the incoming header was missing or malformed and this ID was created by the gateway. */
    public boolean wasReplaced() {
        return replaced;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof CorrelationId that && value.equals(that.value);
    }

    @Override
    public int hashCode() {
        return Objects.hash(value);
    }

    /** The value only; never any rejected input. */
    @Override
    public String toString() {
        return value;
    }
}
