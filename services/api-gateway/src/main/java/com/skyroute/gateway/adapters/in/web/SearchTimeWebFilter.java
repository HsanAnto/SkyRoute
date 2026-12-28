package com.skyroute.gateway.adapters.in.web;

import com.skyroute.gateway.domain.SearchEnding;
import com.skyroute.gateway.domain.SearchSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.DoubleStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponse;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import reactor.core.publisher.Mono;
import reactor.core.publisher.SignalType;

/**
 * Measures each search from its arrival to the end of its answer (BR7.3, BR7.4, NFR11.6). It sees the headers and the
 * end and never the body (NFR2.4), and an error of its own changes no answer (NFR4.8).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class SearchTimeWebFilter implements WebFilter {

    static final String METRIC = "skyroute.search.time";

    /** In seconds. The targets 0.3, 5 and 10 are among them, so the share inside each target is exact. */
    private static final Duration[] LIMITS = DoubleStream.of(
                    0.1, 0.2, 0.3, 0.5, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13.5)
            .mapToObj(seconds -> Duration.ofMillis(Math.round(seconds * 1_000)))
            .toArray(Duration[]::new);

    /** Compared as the route compares it, so that another way to write the same address is measured too. */
    private static final PathPattern SEARCHES = PathPatternParser.defaultInstance.parse("/api/v1/searches");

    private static final Logger log = LoggerFactory.getLogger(SearchTimeWebFilter.class);

    private final MeterRegistry meters;

    /** Every series is published from the start with 0: Prometheus cannot see the increase of one that appears later. */
    public SearchTimeWebFilter(MeterRegistry meters) {
        this.meters = meters;
        for (SearchSummary summary : SearchSummary.values()) {
            timer(new SearchEnding(summary, true));
            timer(new SearchEnding(summary, false));
        }
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        if (!isSearch(exchange.getRequest())) {
            return chain.filter(exchange);
        }
        long arrived = System.nanoTime(); // never goes back, unlike the time of day
        AtomicReference<Throwable> failure = new AtomicReference<>();
        return chain.filter(exchange).doOnError(failure::set).doFinally(end -> {
            Duration time = Duration.ofNanos(System.nanoTime() - arrived);
            record(exchange, end, failure.get(), time);
        });
    }

    private static boolean isSearch(ServerHttpRequest request) {
        return request.getMethod() == HttpMethod.POST
                && SEARCHES.matches(request.getPath().pathWithinApplication());
    }

    private void record(ServerWebExchange exchange, SignalType end, Throwable failure, Duration time) {
        try {
            ending(exchange, end, failure).ifPresent(ending -> timer(ending).record(time));
        } catch (RuntimeException e) {
            log.warn("A search could not be measured", e);
        }
    }

    /**
     * With an error the gateway has nothing to pass on and writes its own answer after this filter. When the browser
     * leaves, the exchange is cancelled.
     */
    private static Optional<SearchEnding> ending(ServerWebExchange exchange, SignalType end, Throwable failure) {
        if (end == SignalType.ON_COMPLETE) {
            HttpStatusCode status = exchange.getResponse().getStatusCode();
            return SearchEnding.withStatus(status == null ? 200 : status.value(), SearchSummaryWebFilter.of(exchange));
        }
        if (failure instanceof ErrorResponse refused) {
            return SearchEnding.withStatus(refused.getStatusCode().value(), SearchSummary.UNKNOWN);
        }
        return Optional.of(SearchEnding.WITHOUT_ANSWER);
    }

    private Timer timer(SearchEnding ending) {
        return Timer.builder(METRIC)
                .description("Time of a search from its arrival at the gateway to the end of its answer")
                .tag("trip_type", label(ending.summary().tripType()))
                .tag("source", label(ending.summary().source()))
                .tag("answered", Boolean.toString(ending.answered()))
                .serviceLevelObjectives(LIMITS)
                .register(meters);
    }

    private static String label(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
