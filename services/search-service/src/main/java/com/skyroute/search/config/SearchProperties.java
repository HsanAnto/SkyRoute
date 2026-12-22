package com.skyroute.search.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed search-service settings. A missing or invalid value stops start-up with a message naming the property
 * (NFR13.2, NFR13.8).
 *
 * @param exchangeRatesFile path of the exchange-rate file (C7)
 * @param ignav how to reach and use provider-ignav (C2)
 */
@Validated
@ConfigurationProperties(prefix = "skyroute.search")
public record SearchProperties(
        @NotBlank String exchangeRatesFile, @NotNull @Valid ProviderSettings ignav) {}
