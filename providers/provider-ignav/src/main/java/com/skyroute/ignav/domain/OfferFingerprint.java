package com.skyroute.ignav.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * The ID of an offer, made from its cabin and flights (BR3.4). Ignav's own token changes from one search to the next,
 * so it cannot be the ID.
 */
final class OfferFingerprint {

    private OfferFingerprint() {}

    static String of(String cabin, List<ProviderOffer.Slice> slices) {
        StringBuilder text = new StringBuilder(cabin == null ? "" : cabin);
        for (ProviderOffer.Slice slice : slices) {
            text.append('/');
            for (ProviderOffer.Segment segment : slice.segments()) {
                text.append('|')
                        .append(segment.carrier())
                        .append(' ')
                        .append(segment.flightNumber())
                        .append(' ')
                        .append(segment.origin())
                        .append(' ')
                        .append(segment.destination())
                        .append(' ')
                        .append(segment.departure());
            }
        }
        try {
            byte[] hash =
                    MessageDigest.getInstance("SHA-256").digest(text.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java platform has SHA-256", e);
        }
    }
}
