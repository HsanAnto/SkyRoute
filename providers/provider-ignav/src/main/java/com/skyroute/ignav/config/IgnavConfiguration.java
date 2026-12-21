package com.skyroute.ignav.config;

import com.skyroute.ignav.adapters.out.http.IgnavClient;
import com.skyroute.ignav.application.IgnavSearchPort;
import com.skyroute.ignav.application.ProviderSearchUseCase;
import com.skyroute.ignav.domain.IgnavOfferMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/** Wires the use case to its port; the application and domain layers have no Spring dependency. */
@Configuration(proxyBeanMethods = false)
public class IgnavConfiguration {

    @Bean
    IgnavSearchPort ignavClient(RestClient.Builder restClientBuilder, IgnavProperties properties) {
        return new IgnavClient(
                restClientBuilder,
                properties.baseUrl(),
                properties.searchPath(),
                properties.apiKeyHeader(),
                properties.apiKey(),
                properties.timeout(),
                properties.connectTimeout());
    }

    @Bean
    ProviderSearchUseCase providerSearchUseCase(IgnavSearchPort ignavClient, IgnavProperties properties) {
        return new ProviderSearchUseCase(ignavClient, new IgnavOfferMapper(), properties.realApi());
    }
}
