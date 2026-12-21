package com.skyroute.gateway.config;

import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsWebFilter;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

/** Cross-origin rules of the gateway (NFR9.4 to NFR9.8, security-design.md). */
@Configuration(proxyBeanMethods = false)
public class GatewayWebConfiguration {

    /**
     * The frontend origin only; {@code GET}, {@code POST}, {@code OPTIONS}; the correlation and trace headers; the
     * correlation ID readable from JavaScript; no credentials; preflight cached for the configured time (10 minutes).
     */
    @Bean
    CorsConfiguration gatewayCorsConfiguration(GatewayProperties properties) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(List.of(properties.cors().allowedOrigin()));
        cors.setAllowedMethods(List.of(HttpMethod.GET.name(), HttpMethod.POST.name(), HttpMethod.OPTIONS.name()));
        cors.setAllowedHeaders(List.of("Content-Type", "X-Correlation-Id", "traceparent", "tracestate"));
        cors.setExposedHeaders(List.of("X-Correlation-Id"));
        cors.setAllowCredentials(false);
        cors.setMaxAge(properties.cors().maxAge());
        return cors;
    }

    /** Applies the rules to every path, before routing, so error answers carry the headers too. */
    @Bean
    CorsWebFilter corsWebFilter(CorsConfiguration gatewayCorsConfiguration) {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", gatewayCorsConfiguration);
        return new CorsWebFilter(source);
    }
}
