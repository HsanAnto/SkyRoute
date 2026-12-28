package com.skyroute.gateway.adapters.in.web;

import com.skyroute.gateway.domain.SearchSummary;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Takes the internal header {@code X-Search-Summary} out of every answer just before its headers are sent, on every
 * route and with every status, also when the gateway writes the answer itself (BR7.3, NFR9.5). Only its meaning stays
 * with the exchange, for {@link SearchTimeWebFilter}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class SearchSummaryWebFilter implements WebFilter {

    static final String HEADER = "X-Search-Summary";

    private static final String ATTRIBUTE = SearchSummaryWebFilter.class.getName() + ".summary";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        ServerHttpResponse response = exchange.getResponse();
        response.beforeCommit(() -> Mono.fromRunnable(() -> exchange.getAttributes()
                .put(ATTRIBUTE, SearchSummary.of(response.getHeaders().remove(HEADER)))));
        return chain.filter(exchange);
    }

    /** What the answer said about the search; unknown while no headers were sent. */
    static SearchSummary of(ServerWebExchange exchange) {
        return exchange.getAttributeOrDefault(ATTRIBUTE, SearchSummary.UNKNOWN);
    }
}
