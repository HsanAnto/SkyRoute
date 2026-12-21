package com.skyroute.gateway.adapters.in.web;

/** Names under which the correlation ID travels: HTTP header, logging context, span attribute and exchange attribute. */
public final class CorrelationContext {

    /** HTTP header carrying the correlation ID (C8). */
    public static final String HEADER = "X-Correlation-Id";

    /** Key in the logging context (MDC) and in the Reactor context; appears as {@code correlationId} in log lines. */
    public static final String LOG_KEY = "correlationId";

    /** Span attribute name (BR2.5). */
    public static final String SPAN_ATTRIBUTE = "correlation.id";

    /** Exchange attribute holding the kept {@code CorrelationId} for later filters and the error handler. */
    public static final String EXCHANGE_ATTRIBUTE = CorrelationContext.class.getName() + ".correlationId";

    private CorrelationContext() {}
}
