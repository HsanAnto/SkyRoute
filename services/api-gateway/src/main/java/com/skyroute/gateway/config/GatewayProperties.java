package com.skyroute.gateway.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Typed gateway settings. A missing or invalid value stops start-up with a message naming the property (NFR13.8).
 *
 * @param searchServiceUrl base URL of search-service ({@code SEARCH_SERVICE_URL})
 * @param cors cross-origin settings for the browser
 */
@Validated
@ConfigurationProperties(prefix = "skyroute.gateway")
public record GatewayProperties(
        @NotNull URI searchServiceUrl, @NotNull @Valid Cors cors) {

    /**
     * Cross-origin settings (NFR9.4 to NFR9.8). The origin is never a wildcard.
     *
     * @param allowedOrigin the frontend origin ({@code FRONTEND_ORIGIN}), for example {@code http://localhost:4200}
     * @param maxAge how long the browser may cache a preflight answer
     */
    public record Cors(
            @NotBlank @Pattern(regexp = "^https?://[^*/\\s]+$", message = "must be a single origin, never a wildcard")
            String allowedOrigin,

            @DefaultValue("10m") Duration maxAge) {}
}
