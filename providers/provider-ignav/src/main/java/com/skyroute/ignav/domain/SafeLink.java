package com.skyroute.ignav.domain;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A booking link that passed our check: a secure web address of a public host (BR4.2). Its text form hides it, because
 * a link can identify a traveler's search.
 */
public final class SafeLink {

    public static final int MAX_LENGTH = 2048;

    private static final String HTTPS = "https";
    private static final Pattern WITH_SCHEME = Pattern.compile("^[A-Za-z][A-Za-z0-9+.-]*://.*");
    private static final List<String> LOCAL_NAMES = List.of(".localhost", ".local", ".internal");

    /** Why a link is not given to the traveler; the address itself is never logged. */
    public enum Refusal {
        NOT_AN_ADDRESS,
        TOO_LONG,
        NOT_HTTPS,
        CREDENTIALS,
        HOST
    }

    /** Exactly one of the two is {@code null}. */
    public record Checked(SafeLink link, Refusal refusal) {}

    private final String value;

    private SafeLink(String value) {
        this.value = value;
    }

    public static Checked check(String address) {
        if (address == null || address.isEmpty() || !address.chars().allMatch(c -> c > ' ' && c <= '~')) {
            return refused(Refusal.NOT_AN_ADDRESS);
        }
        String whole = withScheme(address);
        if (whole.length() > MAX_LENGTH) {
            return refused(Refusal.TOO_LONG);
        }
        URI uri;
        try {
            uri = new URI(whole);
        } catch (URISyntaxException e) {
            return refused(Refusal.NOT_AN_ADDRESS);
        }
        if (!HTTPS.equalsIgnoreCase(uri.getScheme())) {
            return refused(Refusal.NOT_HTTPS);
        }
        if (uri.getRawUserInfo() != null) {
            return refused(Refusal.CREDENTIALS);
        }
        if (uri.getHost() == null) {
            // A name of digits only is not a host for java.net.URI, but a browser reads it as an IP address.
            return refused(isNumber(uri.getRawAuthority()) ? Refusal.HOST : Refusal.NOT_AN_ADDRESS);
        }
        if (!isPublic(uri.getHost())) {
            return refused(Refusal.HOST);
        }
        return new Checked(new SafeLink(HTTPS + whole.substring(HTTPS.length())), null);
    }

    public String value() {
        return value;
    }

    /** Ignav's own examples have no scheme. {@code javascript:...} becomes a host with a wrong port and is refused. */
    private static String withScheme(String address) {
        if (WITH_SCHEME.matcher(address).matches()) {
            return address;
        }
        return address.startsWith("//") ? HTTPS + ":" + address : HTTPS + "://" + address;
    }

    /** A last label that starts with a letter refuses IP addresses, also in decimal and hexadecimal form. */
    private static boolean isPublic(String host) {
        String name = host.toLowerCase(Locale.ROOT);
        if (name.endsWith(".")) {
            name = name.substring(0, name.length() - 1);
        }
        int lastDot = name.lastIndexOf('.');
        return lastDot > 0
                && Character.isLetter(name.charAt(lastDot + 1))
                && LOCAL_NAMES.stream().noneMatch(name::endsWith);
    }

    private static boolean isNumber(String authority) {
        return authority != null && authority.matches("[0-9][0-9a-fA-FxX.]*");
    }

    private static Checked refused(Refusal refusal) {
        return new Checked(null, refusal);
    }

    @Override
    public String toString() {
        return "[hidden]";
    }
}
