package com.skyroute.search.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

/** SHA-256 of a list of values, as 64 hexadecimal characters. */
final class Fingerprint {

    private static final Pattern FORM = Pattern.compile("^[0-9a-f]{64}$");

    /** Between values, so that {@code ab, c} and {@code a, bc} differ. */
    private static final String SEPARATOR = "\u001F";

    private Fingerprint() {}

    static String of(List<String> values) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(String.join(SEPARATOR, values).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("every Java platform has SHA-256", e);
        }
    }

    static boolean isFingerprint(String text) {
        return FORM.matcher(text).matches();
    }
}
