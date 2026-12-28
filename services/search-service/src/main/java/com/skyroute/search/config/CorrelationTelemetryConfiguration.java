package com.skyroute.search.config;

import com.skyroute.search.adapters.in.web.CorrelationIdFilter;
import com.skyroute.search.adapters.out.telemetry.LinkTelemetry;
import com.skyroute.search.adapters.out.telemetry.SearchTelemetry;
import io.micrometer.common.KeyValue;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationView;
import io.micrometer.tracing.exporter.SpanExportingPredicate;
import java.util.Map;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** What every span of the service has in common. */
@Configuration(proxyBeanMethods = false)
public class CorrelationTelemetryConfiguration {

    private static final String DATABASE = "db.system";
    private static final String REDIS = "redis";

    /**
     * Adds {@code correlation.id} to every observation when it starts (NFR11.1). At the end would be too late for
     * Redis: its spans end on a thread of the Redis client that knows nothing about the request. They also start
     * there, so the ID is then taken from the observation around them.
     */
    @Bean
    ObservationHandler<Observation.Context> correlationIdObservationHandler() {
        return new ObservationHandler<>() {
            @Override
            public void onStart(Observation.Context context) {
                String correlationId = MDC.get(CorrelationIdFilter.LOG_KEY);
                if (correlationId == null) {
                    correlationId = fromParent(context.getParentObservation());
                }
                if (correlationId != null) {
                    context.addHighCardinalityKeyValue(KeyValue.of(CorrelationIdFilter.SPAN_ATTRIBUTE, correlationId));
                }
            }

            @Override
            public boolean supportsContext(Observation.Context context) {
                return true;
            }
        };
    }

    private static String fromParent(ObservationView parent) {
        if (parent == null) {
            return null;
        }
        KeyValue value = parent.getContextView().getHighCardinalityKeyValue(CorrelationIdFilter.SPAN_ATTRIBUTE);
        return value == null ? null : value.getValue();
    }

    /** Redis is also used outside requests, to connect and to read the quota gauges; those spans say nothing. */
    @Bean
    SpanExportingPredicate onlyRedisSpansOfRequests() {
        return span -> {
            Map<String, String> tags = span.getTags();
            return !(isRoot(span.getParentId()) && REDIS.equals(tags.get(DATABASE)));
        };
    }

    /** OpenTelemetry writes a missing parent as an ID of zeros. */
    private static boolean isRoot(String parentId) {
        return parentId == null || parentId.chars().allMatch(digit -> digit == '0');
    }

    /** The calls to a provider have their own timer, {@code skyroute.provider.search}. */
    @Bean
    MeterFilter noAutomaticTimerForTheSiteSpan() {
        return MeterFilter.denyNameStartsWith(SearchTelemetry.SITE_SPAN);
    }

    @Bean
    MeterFilter noAutomaticTimerForTheCallSpan() {
        return MeterFilter.denyNameStartsWith(SearchTelemetry.CALL_SPAN);
    }

    /** The span {@code booking.link} has its own timer, {@code skyroute.booking.link.duration}. */
    @Bean
    MeterFilter noAutomaticTimerForThePressSpan() {
        return MeterFilter.denyNameStartsWith(LinkTelemetry.OBSERVATION);
    }
}
