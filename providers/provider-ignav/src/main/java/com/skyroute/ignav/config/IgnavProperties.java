package com.skyroute.ignav.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Typed Ignav settings. A missing or invalid value stops start-up with a message naming the property (NFR13.8).
 *
 * @param baseUrl base URL of the Ignav API or of its WireMock stand-in ({@code IGNAV_BASE_URL})
 * @param searchPath path of the search operation ({@code IGNAV_SEARCH_PATH})
 * @param apiKeyHeader name of the header that carries the key ({@code IGNAV_API_KEY_HEADER})
 * @param apiKey the key, from the {@code IGNAV_API_KEY} environment variable only; optional in phase 0
 * @param realApi whether {@code baseUrl} is the real Ignav API ({@code IGNAV_REAL_API}); reported as {@code realCall}
 * @param timeout total time for one call, connect included (2 s)
 * @param connectTimeout connect time inside {@code timeout} (1 s)
 */
@Validated
@ConfigurationProperties(prefix = "skyroute.ignav")
public record IgnavProperties(
        @NotNull URI baseUrl,
        @NotBlank String searchPath,
        @NotBlank String apiKeyHeader,
        String apiKey,
        @DefaultValue("false") boolean realApi,
        @DefaultValue("2s") Duration timeout,
        @DefaultValue("1s") Duration connectTimeout) {

    /** Whether a key is configured; phase 0 runs without one. */
    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    /** Never prints the key. */
    @Override
    public String toString() {
        return "IgnavProperties[baseUrl=" + baseUrl + ", searchPath=" + searchPath + ", apiKeyHeader=" + apiKeyHeader
                + ", apiKey=" + (hasApiKey() ? "<set>" : "<not set>") + ", realApi=" + realApi + ", timeout="
                + timeout + ", connectTimeout=" + connectTimeout + "]";
    }
}
