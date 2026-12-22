package com.skyroute.gateway.adapters.in.web;

import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Replaces the routing errors of offer details and airports by one without the address, before they are recorded on the
 * spans or reach the default handler, which logs the whole address: an offer ID and the text typed to find an airport
 * are in neither (NFR15.1, NFR15.2).
 */
@Component
public class OfferErrorWebFilter implements WebFilter {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        if (!OfferPath.isPrivate(exchange.getRequest().getPath().value())) {
            return chain.filter(exchange);
        }
        return chain.filter(exchange).onErrorMap(OfferErrorWebFilter::quotesTheAddress, RoutingFailure::new);
    }

    /** A status chosen on purpose, for example 405, is left to the default handler. */
    private static boolean quotesTheAddress(Throwable ex) {
        return !(ex instanceof ResponseStatusException)
                || GatewayProblemHandler.classify(ex).isPresent();
    }
}
