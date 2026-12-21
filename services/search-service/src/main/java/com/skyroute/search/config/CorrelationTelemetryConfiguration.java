package com.skyroute.search.config;

import com.skyroute.search.adapters.in.web.CorrelationIdFilter;
import io.micrometer.common.KeyValue;
import io.micrometer.observation.ObservationFilter;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Adds {@code correlation.id} to every span stopped while a request's correlation ID is in the logging context. */
@Configuration(proxyBeanMethods = false)
public class CorrelationTelemetryConfiguration {

    @Bean
    ObservationFilter correlationIdObservationFilter() {
        return context -> {
            if (context.getHighCardinalityKeyValue(CorrelationIdFilter.SPAN_ATTRIBUTE) == null) {
                String correlationId = MDC.get(CorrelationIdFilter.LOG_KEY);
                if (correlationId != null) {
                    context.addHighCardinalityKeyValue(KeyValue.of(CorrelationIdFilter.SPAN_ATTRIBUTE, correlationId));
                }
            }
            return context;
        };
    }
}
