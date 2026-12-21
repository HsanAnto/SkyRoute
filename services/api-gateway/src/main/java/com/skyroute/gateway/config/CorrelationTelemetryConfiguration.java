package com.skyroute.gateway.config;

import com.skyroute.gateway.adapters.in.web.CorrelationContext;
import io.micrometer.common.KeyValue;
import io.micrometer.context.ContextRegistry;
import io.micrometer.context.ThreadLocalAccessor;
import io.micrometer.observation.ObservationFilter;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Puts the correlation ID into log lines and spans (BR2.4, BR2.5).
 *
 * <p>The gateway is reactive, so a request can hop threads. The correlation filter writes the kept ID into the Reactor
 * context; with {@code spring.reactor.context-propagation=auto} the accessor registered here copies it into the
 * logging context (MDC) around every operator and removes it afterwards.
 */
@Configuration(proxyBeanMethods = false)
public class CorrelationTelemetryConfiguration {

    static {
        ContextRegistry.getInstance().registerThreadLocalAccessor(new CorrelationIdMdcAccessor());
    }

    /**
     * Adds {@code correlation.id} to every observation (and so every span) stopped while a correlation ID is in the
     * logging context, for example the gateway's own client span to search-service.
     */
    @Bean
    ObservationFilter correlationIdObservationFilter() {
        return context -> {
            if (context.getHighCardinalityKeyValue(CorrelationContext.SPAN_ATTRIBUTE) == null) {
                String correlationId = MDC.get(CorrelationContext.LOG_KEY);
                if (correlationId != null) {
                    context.addHighCardinalityKeyValue(KeyValue.of(CorrelationContext.SPAN_ATTRIBUTE, correlationId));
                }
            }
            return context;
        };
    }

    /** Bridges the Reactor context key {@code correlationId} and the MDC entry of the same name. */
    static final class CorrelationIdMdcAccessor implements ThreadLocalAccessor<String> {

        @Override
        public Object key() {
            return CorrelationContext.LOG_KEY;
        }

        @Override
        public String getValue() {
            return MDC.get(CorrelationContext.LOG_KEY);
        }

        @Override
        public void setValue(String value) {
            MDC.put(CorrelationContext.LOG_KEY, value);
        }

        @Override
        public void setValue() {
            MDC.remove(CorrelationContext.LOG_KEY);
        }
    }
}
