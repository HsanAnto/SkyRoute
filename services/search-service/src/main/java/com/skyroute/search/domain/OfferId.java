package com.skyroute.search.domain;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Public identifier of an offer. Its text is opaque to clients and safe in a web address. It names the search the
 * offer belongs to, so offer details need no second index. It carries no secret and grants no access.
 *
 * @param provider the provider
 * @param providerOfferId the provider's own ID, exactly as received; for SkyRoute Air it becomes part of an address
 * @param searchFingerprint fingerprint of the {@link SearchKey}; {@code null} for a provider that is never stored
 */
public record OfferId(Provider provider, String providerOfferId, String searchFingerprint) {

    public static final int MAX_LENGTH = 512;

    private static final char SEPARATOR = '.';

    /** The provider is asked with the ID in the address, so nothing in it may have a meaning there (NFR9.3). */
    private static final Pattern SAFE_IN_A_PATH = Pattern.compile("^[A-Za-z0-9_-]{1,256}$");

    public OfferId {
        if (provider == null || !isValid(provider, providerOfferId)) {
            throw new IllegalArgumentException("provider and offer ID are required");
        }
        if (searchFingerprint != null && !Fingerprint.isFingerprint(searchFingerprint)) {
            throw new IllegalArgumentException("not a search fingerprint");
        }
    }

    /** Whether a provider may use this text to name an offer (C2). */
    static boolean isValid(Provider provider, String providerOfferId) {
        return ProviderOffer.isValidId(providerOfferId)
                && (provider != Provider.SKYROUTE_AIR
                        || SAFE_IN_A_PATH.matcher(providerOfferId).matches());
    }

    public String text() {
        String content = provider.name()
                + SEPARATOR
                + (searchFingerprint == null ? "" : searchFingerprint)
                + SEPARATOR
                + providerOfferId;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(content.getBytes(StandardCharsets.US_ASCII));
    }

    /** Reads the text of an ID; nothing when it is not exactly one that {@link #text()} writes (BR7.3). */
    public static Optional<OfferId> read(String text) {
        if (text == null || text.length() > MAX_LENGTH) {
            return Optional.empty();
        }
        try {
            String content = new String(Base64.getUrlDecoder().decode(text), StandardCharsets.US_ASCII);
            String[] parts = content.split("\\.", 3);
            if (parts.length != 3) {
                return Optional.empty();
            }
            OfferId id =
                    new OfferId(Provider.of(parts[0]).orElse(null), parts[2], parts[1].isEmpty() ? null : parts[1]);
            return id.text().equals(text) ? Optional.of(id) : Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
