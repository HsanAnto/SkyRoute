package com.skyroute.search.config;

import com.skyroute.search.adapters.out.http.IgnavProviderClient;
import com.skyroute.search.application.ProviderSearchPort;
import com.skyroute.search.application.SearchUseCase;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/** Wires the use case to its port; the application layer itself has no Spring dependency. */
@Configuration(proxyBeanMethods = false)
public class SearchServiceConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    ProviderSearchPort ignavProviderClient(
            RestClient.Builder restClientBuilder, SearchProperties properties, ObservationRegistry observations) {
        SearchProperties.Provider ignav = properties.ignav();
        return new IgnavProviderClient(
                restClientBuilder, ignav.baseUrl(), ignav.timeout(), ignav.connectTimeout(), observations);
    }

    @Bean
    SearchUseCase searchUseCase(ProviderSearchPort ignavProviderClient, Clock clock) {
        return new SearchUseCase(
                ignavProviderClient, clock, () -> UUID.randomUUID().toString());
    }
}
