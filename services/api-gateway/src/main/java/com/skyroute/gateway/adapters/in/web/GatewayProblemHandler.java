package com.skyroute.gateway.adapters.in.web;

import com.skyroute.gateway.domain.CorrelationId;
import io.micrometer.common.KeyValue;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.http.server.reactive.observation.ServerRequestObservationContext;
import org.springframework.stereotype.Component;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsProcessor;
import org.springframework.web.cors.reactive.CorsUtils;
import org.springframework.web.cors.reactive.DefaultCorsProcessor;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;
import reactor.core.publisher.Mono;
import reactor.netty.internal.shaded.reactor.pool.PoolAcquireTimeoutException;

/**
 * Turns routing failures into RFC 9457 Problem Details owned by the gateway (C8, infrastructure-specification.md):
 *
 * <ul>
 *   <li>the routed service did not answer within the route timeout: {@code 504 /problems/upstream-timeout};
 *   <li>the routed service cannot be reached, or no connection to it became free in time: {@code 503 /problems/service-unavailable}.
 * </ul>
 *
 * On offer details and airports any other routing failure is answered here too, with a plain {@code 500}, because the
 * default handler would log the address with the offer ID or the typed text (NFR15.1, NFR15.2).
 *
 * <p>Every answer carries {@code correlationId}, the {@code X-Correlation-Id} header and the CORS headers for the frontend
 * origin. Any other error on another path is left to the default handler. Runs before Spring Boot's default handler (order -1).
 */
@Component
@Order(-2)
public class GatewayProblemHandler implements WebExceptionHandler {

    static final String UPSTREAM_TIMEOUT = "/problems/upstream-timeout";
    static final String SERVICE_UNAVAILABLE = "/problems/service-unavailable";

    private static final Logger log = LoggerFactory.getLogger(GatewayProblemHandler.class);
    private static final MediaType PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON;

    private final CorsConfiguration corsConfiguration;
    private final CorsProcessor corsProcessor = new DefaultCorsProcessor();

    public GatewayProblemHandler(CorsConfiguration gatewayCorsConfiguration) {
        this.corsConfiguration = gatewayCorsConfiguration;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        Optional<Problem> problem = classify(ex);
        ServerHttpResponse response = exchange.getResponse();
        if (problem.isEmpty() || response.isCommitted()) {
            return Mono.error(ex);
        }

        CorrelationId correlationId = correlationIdOf(exchange);
        Problem answer = problem.get();
        recordOnSpan(exchange, ex, answer);
        logFailure(correlationId, answer, ex);

        response.setStatusCode(answer.status());
        response.getHeaders().setContentType(PROBLEM_JSON);
        response.getHeaders().set(CorrelationContext.HEADER, correlationId.value());
        if (CorsUtils.isCorsRequest(exchange.getRequest())) {
            corsProcessor.process(corsConfiguration, exchange);
        }

        byte[] body = answer.toJson(
                        OfferPath.withoutId(exchange.getRequest().getPath().value()), correlationId.value())
                .getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = response.bufferFactory().wrap(body);
        response.getHeaders().setContentLength(body.length);
        return response.writeWith(Mono.just(buffer));
    }

    static Optional<Problem> classify(Throwable ex) {
        if (ex instanceof RoutingFailure failure) {
            return Optional.of(failure.problem());
        }
        if (hasCause(ex, ConnectException.class)
                || hasCause(ex, UnknownHostException.class)
                || hasCause(ex, NoRouteToHostException.class)
                // The pool's own timeout is also a TimeoutException, so it is checked before the general one below.
                || hasCause(ex, PoolAcquireTimeoutException.class)) {
            return Optional.of(Problem.SERVICE_UNAVAILABLE);
        }
        if (ex instanceof ResponseStatusException rse) {
            if (rse.getStatusCode().value() == HttpStatus.GATEWAY_TIMEOUT.value()) {
                return Optional.of(Problem.UPSTREAM_TIMEOUT);
            }
            if (rse.getStatusCode().value() == HttpStatus.SERVICE_UNAVAILABLE.value()) {
                return Optional.of(Problem.SERVICE_UNAVAILABLE);
            }
        }
        if (hasCause(ex, TimeoutException.class)) {
            return Optional.of(Problem.UPSTREAM_TIMEOUT);
        }
        return Optional.empty();
    }

    private static boolean hasCause(Throwable ex, Class<? extends Throwable> type) {
        for (Throwable current = ex; current != null; current = current.getCause()) {
            if (type.isInstance(current)) {
                return true;
            }
            if (current.getCause() == current) {
                return false;
            }
        }
        return false;
    }

    private static CorrelationId correlationIdOf(ServerWebExchange exchange) {
        Object stored = exchange.getAttribute(CorrelationContext.EXCHANGE_ATTRIBUTE);
        return stored instanceof CorrelationId id ? id : CorrelationId.newId();
    }

    private static void recordOnSpan(ServerWebExchange exchange, Throwable ex, Problem problem) {
        ServerRequestObservationContext.findCurrent(exchange.getAttributes()).ifPresent(context -> {
            context.setError(ex);
            context.addHighCardinalityKeyValue(KeyValue.of("problem.type", problem.type()));
        });
    }

    private static void logFailure(CorrelationId correlationId, Problem problem, Throwable ex) {
        MDC.put(CorrelationContext.LOG_KEY, correlationId.value());
        try {
            if (problem == Problem.INTERNAL_ERROR) {
                // Not an expected failure of the route, so the stack is needed to find the fault.
                log.error("Routing failed with {} {}", problem.status().value(), problem.type(), ex);
                return;
            }
            log.warn(
                    "Routing failed with {} {}: {}",
                    problem.status().value(),
                    problem.type(),
                    ex instanceof RoutingFailure
                            ? ex.getMessage()
                            : ex.getClass().getSimpleName());
        } finally {
            MDC.remove(CorrelationContext.LOG_KEY);
        }
    }

    /** The Problems the gateway answers with. */
    enum Problem {
        UPSTREAM_TIMEOUT(
                HttpStatus.GATEWAY_TIMEOUT,
                GatewayProblemHandler.UPSTREAM_TIMEOUT,
                "Upstream timeout",
                "The service did not answer in time."),
        SERVICE_UNAVAILABLE(
                HttpStatus.SERVICE_UNAVAILABLE,
                GatewayProblemHandler.SERVICE_UNAVAILABLE,
                "Service unavailable",
                "The service cannot be reached."),
        INTERNAL_ERROR(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "about:blank",
                "Internal Server Error",
                "The request could not be completed.");

        private final HttpStatus status;
        private final String type;
        private final String title;
        private final String detail;

        Problem(HttpStatus status, String type, String title, String detail) {
            this.status = status;
            this.type = type;
            this.title = title;
            this.detail = detail;
        }

        HttpStatus status() {
            return status;
        }

        String type() {
            return type;
        }

        /**
         * Builds the Problem Details body. Every value is a constant or a validated UUID; the request path is escaped.
         */
        String toJson(String instance, String correlationId) {
            return "{\"type\":\"" + type + "\",\"title\":\"" + title + "\",\"status\":" + status.value()
                    + ",\"detail\":\"" + detail + "\",\"instance\":\"" + escape(instance)
                    + "\",\"correlationId\":\"" + correlationId + "\"}";
        }

        private static String escape(String text) {
            StringBuilder out = new StringBuilder(text.length());
            for (char c : text.toCharArray()) {
                switch (c) {
                    case '"' -> out.append("\\\"");
                    case '\\' -> out.append("\\\\");
                    default -> {
                        if (c < 0x20) {
                            out.append(String.format("\\u%04x", (int) c));
                        } else {
                            out.append(c);
                        }
                    }
                }
            }
            return out.toString();
        }
    }
}
