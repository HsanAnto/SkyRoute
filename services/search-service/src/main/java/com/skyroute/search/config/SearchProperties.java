package com.skyroute.search.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Typed search-service settings. A missing or invalid value stops start-up with a message naming the property
 * (NFR13.8).
 *
 * @param ignav how to reach provider-ignav (C2)
 */
@Validated
@ConfigurationProperties(prefix = "skyroute.search")
public record SearchProperties(@NotNull @Valid Provider ignav) {

    /**
     * One provider adapter.
     *
     * @param baseUrl base URL of the adapter ({@code PROVIDER_IGNAV_URL}), without {@code /internal/v1}
     * @param timeout total time for one call, connect included (3 s, C2)
     * @param connectTimeout connect time inside {@code timeout} (1 s)
     */
    public record Provider(
            @NotNull URI baseUrl,
            @DefaultValue("3s") Duration timeout,
            @DefaultValue("1s") Duration connectTimeout) {}
}
