package com.skyroute.ignav.domain;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/**
 * Whether this adapter talks to the stand-in or to the real Ignav, decided once at the start from one switch
 * (BR1.1 to BR1.3). The stand-in has no field for a key, and the real mode has none for an address.
 */
public sealed interface CallMode {

    String REAL_API = "IGNAV_REAL_API";
    String API_KEY = "IGNAV_API_KEY";
    String BASE_URL = "IGNAV_BASE_URL";

    /** The only address real calls go to. It is not a setting. */
    URI IGNAV = URI.create("https://ignav.com");

    record StandIn(URI address) implements CallMode {
        @Override
        public IgnavTarget target() {
            return new IgnavTarget(address, null, false);
        }
    }

    record Real(ApiKey apiKey) implements CallMode {
        @Override
        public IgnavTarget target() {
            return new IgnavTarget(IGNAV, apiKey, true);
        }
    }

    IgnavTarget target();

    /**
     * @param realCalls the switch as text; only exactly {@code true} turns real calls on, because Spring would also
     *     accept {@code yes}, {@code on}, {@code 1} and {@code TRUE}
     * @param standInAddress used only when real calls are off
     * @param apiKey used only when real calls are on, and dropped otherwise
     * @param testProfile automated tests never call Ignav
     * @throws InvalidSettingException for every unsafe or incomplete combination
     */
    static CallMode resolve(String realCalls, String standInAddress, String apiKey, boolean testProfile) {
        if (!"true".equals(realCalls)) {
            return new StandIn(standInAddress(standInAddress));
        }
        if (testProfile) {
            throw new InvalidSettingException(
                    REAL_API, "is true in the test profile", "Automated tests never call Ignav; set it to false.");
        }
        return new Real(ApiKey.of(apiKey));
    }

    private static URI standInAddress(String text) {
        if (text == null || text.isBlank()) {
            throw new InvalidSettingException(BASE_URL, "is missing", "Set it to the address of the Ignav stand-in.");
        }
        URI address;
        try {
            address = new URI(text);
        } catch (URISyntaxException e) {
            throw notAnAddress();
        }
        String scheme = address.getScheme();
        if (address.getHost() == null || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) {
            throw notAnAddress();
        }
        String host = address.getHost().toLowerCase(Locale.ROOT);
        if (host.endsWith(".")) {
            host = host.substring(0, host.length() - 1);
        }
        if (host.equals(IGNAV.getHost()) || host.endsWith("." + IGNAV.getHost())) {
            throw new InvalidSettingException(
                    BASE_URL,
                    "points at Ignav itself",
                    "It is the address of the stand-in. Real calls are turned on with IGNAV_REAL_API=true.");
        }
        return address;
    }

    private static InvalidSettingException notAnAddress() {
        return new InvalidSettingException(
                BASE_URL, "is not a web address", "Use a full address, for example http://localhost:8099.");
    }
}
