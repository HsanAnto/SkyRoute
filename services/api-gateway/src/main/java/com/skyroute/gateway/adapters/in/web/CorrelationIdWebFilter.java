package com.skyroute.gateway.adapters.in.web;

import com.skyroute.gateway.domain.CorrelationId;
import io.micrometer.common.KeyValue;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.observation.ServerRequestObservationContext;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.util.context.Context;

/**
 * Runs before anything else in the gateway (C8, BR2.2, BR2.3):
 *
 * <ol>
 *   <li>applies {@link CorrelationId} to the incoming {@code X-Correlation-Id};
 *   <li>forwards the kept value downstream (the route copies request headers);
 *   <li>echoes it on every response, error answers included;
 *   <li>stores it for the error handler, the logging context and the server span ({@code correlation.id}).
 * </ol>
 *
 * The rejected input is dropped here and never reaches a log line, a span or a response.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdWebFilter implements WebFilter {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        CorrelationId correlationId =
                CorrelationId.fromHeader(exchange.getRequest().getHeaders().getFirst(CorrelationContext.HEADER));
        String value = correlationId.value();

        ServerHttpRequest request = exchange.getRequest()
                .mutate()
                .headers(headers -> headers.set(CorrelationContext.HEADER, value))
                .build();
        ServerWebExchange mutated = exchange.mutate().request(request).build();
        mutated.getAttributes().put(CorrelationContext.EXCHANGE_ATTRIBUTE, correlationId);

        mutated.getResponse().getHeaders().set(CorrelationContext.HEADER, value);
        mutated.getResponse().beforeCommit(() -> {
            mutated.getResponse().getHeaders().set(CorrelationContext.HEADER, value);
            return Mono.empty();
        });

        ServerRequestObservationContext.findCurrent(exchange.getAttributes())
                .ifPresent(context ->
                        context.addHighCardinalityKeyValue(KeyValue.of(CorrelationContext.SPAN_ATTRIBUTE, value)));

        return chain.filter(mutated).contextWrite(Context.of(CorrelationContext.LOG_KEY, value));
    }
}
