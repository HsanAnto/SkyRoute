package com.skyroute.ignav.config;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Typed Ignav settings. The first three are plain text and are read only by the call mode, which decides what they
 * mean and refuses unsafe combinations.
 *
 * @param realApi {@code IGNAV_REAL_API}: exactly {@code true} turns real calls on
 * @param baseUrl {@code IGNAV_BASE_URL}: address of the stand-in; not used for real calls
 * @param apiKey {@code IGNAV_API_KEY}: used only for real calls
 * @param includeAgencies {@code IGNAV_INCLUDE_AGENCIES}: whether fares and links of travel agencies are also used
 * @param searchTimeout longest time for a search, connect included ({@code IGNAV_SEARCH_TIMEOUT_MS})
 * @param linkTimeout longest time for a link lookup, connect included ({@code IGNAV_LINK_TIMEOUT_MS})
 * @param connectTimeout longest time to connect, inside the other two
 */
@Validated
@ConfigurationProperties(prefix = "skyroute.ignav")
public record IgnavProperties(
        String realApi,
        String baseUrl,
        String apiKey,
        boolean includeAgencies,

        @NotNull @DurationMin(millis = 1) @DefaultValue("3700ms")
        Duration searchTimeout,

        @NotNull @DurationMin(millis = 1) @DefaultValue("3200ms")
        Duration linkTimeout,

        @NotNull @DurationMin(millis = 1) @DefaultValue("1s")
        Duration connectTimeout) {

    /** Never prints the key. */
    @Override
    public String toString() {
        return "IgnavProperties[realApi=" + realApi + ", baseUrl=" + baseUrl + ", apiKey="
                + (apiKey == null || apiKey.isBlank() ? "[not set]" : "[hidden]") + ", includeAgencies="
                + includeAgencies + ", searchTimeout=" + searchTimeout + ", linkTimeout=" + linkTimeout
                + ", connectTimeout=" + connectTimeout + "]";
    }
}
