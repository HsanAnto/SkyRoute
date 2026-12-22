package com.skyroute.ignav.config;

import com.skyroute.ignav.adapters.in.web.CorrelationIdFilter;
import com.skyroute.ignav.adapters.out.telemetry.IgnavTelemetry;
import io.micrometer.common.KeyValue;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.observation.ObservationFilter;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** What the spans of the service have in common. */
@Configuration(proxyBeanMethods = false)
public class CorrelationTelemetryConfiguration {

    /** Adds {@code correlation.id} to every span stopped while the ID is in the logging context. */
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

    /** The span {@code ignav.call} has its own timer, {@code skyroute.ignav.calls}. */
    @Bean
    MeterFilter noAutomaticTimerForTheIgnavSpan() {
        return MeterFilter.denyNameStartsWith(IgnavTelemetry.OBSERVATION);
    }
}
