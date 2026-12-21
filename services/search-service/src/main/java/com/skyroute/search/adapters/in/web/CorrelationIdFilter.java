package com.skyroute.search.adapters.in.web;

import io.micrometer.common.KeyValue;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.filter.ServerHttpObservationFilter;

/**
 * Reads {@code X-Correlation-Id} from the request (the gateway has already normalized it), puts it into the logging
 * context and the server span, echoes it, and clears the logging context after the request (BR2.3, BR2.4, BR2.5).
 *
 * <p>Runs right after the server observation filter so the span exists. A request that reaches the service without a
 * well-formed ID (for example a direct call on the Compose network) gets a new lowercase UUID; the rejected value is
 * never logged or traced.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class CorrelationIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Correlation-Id";
    public static final String LOG_KEY = "correlationId";
    public static final String SPAN_ATTRIBUTE = "correlation.id";

    private static final int UUID_LENGTH = 36;
    private static final Pattern UUID_PATTERN =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String correlationId = normalize(request.getHeader(HEADER));
        MDC.put(LOG_KEY, correlationId);
        ServerHttpObservationFilter.findObservationContext(request)
                .ifPresent(context -> context.addHighCardinalityKeyValue(KeyValue.of(SPAN_ATTRIBUTE, correlationId)));
        response.setHeader(HEADER, correlationId);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(LOG_KEY);
        }
    }

    /** Keeps a well-formed UUID (lowercase), otherwise creates a new one. Length is checked before the pattern. */
    static String normalize(String value) {
        if (value != null
                && value.length() == UUID_LENGTH
                && UUID_PATTERN.matcher(value).matches()) {
            return value.toLowerCase(Locale.ROOT);
        }
        return UUID.randomUUID().toString();
    }
}
