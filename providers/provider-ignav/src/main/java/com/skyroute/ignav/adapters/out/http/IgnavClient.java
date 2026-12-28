package com.skyroute.ignav.adapters.out.http;

import com.skyroute.ignav.application.IgnavAnswer;
import com.skyroute.ignav.application.IgnavCode;
import com.skyroute.ignav.application.IgnavPort;
import com.skyroute.ignav.application.LinkOptions;
import com.skyroute.ignav.application.ProviderSearchQuery;
import com.skyroute.ignav.domain.BookingToken;
import com.skyroute.ignav.domain.IgnavTarget;
import com.skyroute.ignav.domain.Itinerary;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import javax.net.ssl.SSLHandshakeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Calls Ignav or its stand-in: one call for each request, never repeated and never redirected, because each real call
 * uses the allowance (BR1.4). The paths and the name of the key header are fixed here, so no setting can send the key
 * to another place. The whole call, reading included, runs on its own virtual thread and is cancelled when its time is
 * over (NFR1.1, NFR1.4). This class is one of the two places where phase 2 can add the retry and the circuit breaker.
 *
 * <p>Each call has a connection of its own, which is closed when the call ends, however it ends. With one client for all
 * calls that cannot be done at once: closing an answer early only shuts down the sending side, and the socket stays open
 * until the thread of the client wakes up, up to 3 s later. Only {@link HttpClient#shutdownNow()} wakes it, and it ends
 * every call of its client.
 */
public class IgnavClient implements IgnavPort {

    static final String ONE_WAY_PATH = "/api/fares/one-way";
    static final String ROUND_TRIP_PATH = "/api/fares/round-trip";
    static final String LINKS_PATH = "/api/fares/booking-links";
    static final String KEY_HEADER = "X-Api-Key";
    static final int MAX_ANSWER_BYTES = 5 * 1024 * 1024;
    static final int MAX_ERROR_BYTES = 16 * 1024;

    private static final Logger log = LoggerFactory.getLogger(IgnavClient.class);

    /** Builds the requests; each call gives it a connection of its own. */
    private final RestClient restClient;

    private final Duration connectTimeout;
    /** A second guard; the time limiters are the ones that count. */
    private final Duration readTimeout;

    private final boolean realCall;
    private final boolean includeAgencies;
    private final TimeLimiter searchLimit;
    private final TimeLimiter linkLimit;
    private final ExecutorService executor;

    /**
     * @param includeAgencies whether Ignav may also answer fares and links of travel agencies
     * @param searchTimeout longest time for a whole search
     * @param linkTimeout longest time for a whole link lookup
     * @param connectTimeout longest time to connect, inside the other two
     * @param executor must carry the log context and the current span to the thread of the call
     */
    public IgnavClient(
            IgnavTarget target,
            boolean includeAgencies,
            Duration searchTimeout,
            Duration linkTimeout,
            Duration connectTimeout,
            ExecutorService executor) {
        this.connectTimeout = connectTimeout;
        this.readTimeout = searchTimeout.compareTo(linkTimeout) > 0 ? searchTimeout : linkTimeout;
        // Not the application's builder: that one adds trace headers, and Ignav gets none of ours (NFR11.2).
        RestClient.Builder builder =
                RestClient.builder().baseUrl(target.address().toString());
        if (target.apiKey() != null) {
            builder.defaultHeader(KEY_HEADER, target.apiKey().value());
        }
        this.restClient = builder.build();
        this.realCall = target.realCall();
        this.includeAgencies = includeAgencies;
        this.searchLimit = limiter("ignav-search", searchTimeout);
        this.linkLimit = limiter("ignav-link", linkTimeout);
        this.executor = executor;
    }

    private static TimeLimiter limiter(String name, Duration timeout) {
        return TimeLimiter.of(
                name,
                TimeLimiterConfig.custom()
                        .timeoutDuration(timeout)
                        .cancelRunningFuture(true)
                        .build());
    }

    @Override
    public <T> IgnavAnswer<List<T>> search(ProviderSearchQuery query, Function<Itinerary, T> map) {
        return call(
                searchLimit,
                query.returnDate() == null ? ONE_WAY_PATH : ROUND_TRIP_PATH,
                IgnavRequests.FareRequest.of(query, includeAgencies),
                body -> IgnavAnswers.itineraries(body, map));
    }

    @Override
    public IgnavAnswer<LinkOptions> bookingLinks(BookingToken token) {
        return call(
                linkLimit,
                LINKS_PATH,
                IgnavRequests.LinksRequest.of(token, includeAgencies),
                IgnavAnswers::linkOptions);
    }

    private HttpClient newConnection() {
        return HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .followRedirects(HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    private RestClient over(HttpClient connection) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(connection);
        requestFactory.setReadTimeout(readTimeout);
        return restClient.mutate().requestFactory(requestFactory).build();
    }

    private interface BodyReader<T> {
        T read(InputStream body) throws IOException;
    }

    @SuppressWarnings("java:S2221") // every failure must become an answer, so that a call that was sent is reported
    private <T> IgnavAnswer<T> call(TimeLimiter limit, String path, Object request, BodyReader<T> reader) {
        AtomicInteger status = new AtomicInteger(); // 0 until a status arrives
        HttpClient connection = newConnection();
        try {
            return limit.executeFutureSupplier(
                    () -> executor.submit(() -> exchange(over(connection), path, request, reader, status)));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return broken(e, status.get());
        } catch (Exception e) {
            return broken(e, status.get());
        } finally {
            connection.shutdownNow();
        }
    }

    private <T> IgnavAnswer<T> exchange(
            RestClient client, String path, Object request, BodyReader<T> reader, AtomicInteger status) {
        return client.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(request)
                .exchange((sent, response) -> {
                    status.set(response.getStatusCode().value());
                    return read(response, reader);
                });
    }

    private <T> IgnavAnswer<T> read(ClientHttpResponse response, BodyReader<T> reader) throws IOException {
        // Closed here, because RestClient would first read the rest of a too large answer.
        try (InputStream body = response.getBody()) {
            if (response.getStatusCode().is2xxSuccessful()) {
                return IgnavAnswer.content(realCall, reader.read(new LimitedInputStream(body, MAX_ANSWER_BYTES)));
            }
            return IgnavAnswer.error(
                    realCall, response.getStatusCode().value(), IgnavAnswers.code(body.readNBytes(MAX_ERROR_BYTES)));
        }
    }

    /**
     * The answer of a call that did not end well. What matters for the allowance is whether the request was sent: only
     * without a connection is it certain that Ignav received nothing (ADR 0007).
     */
    private <T> IgnavAnswer<T> broken(Exception failure, int status) {
        // Only the kind of failure: its text could repeat a part of the answer.
        log.debug("Call to Ignav ended with {}", failure.getClass().getName());
        if (status >= 200 && status < 300) {
            return IgnavAnswer.unreadable(realCall);
        }
        if (status != 0) {
            return IgnavAnswer.error(realCall, status, IgnavCode.UNKNOWN);
        }
        // First, because a connect timeout is also a kind of timeout.
        if (hasCause(
                failure,
                ConnectException.class,
                UnknownHostException.class,
                UnresolvedAddressException.class,
                HttpConnectTimeoutException.class,
                SSLHandshakeException.class)) {
            return IgnavAnswer.unreachable(realCall);
        }
        return hasCause(failure, TimeoutException.class, HttpTimeoutException.class)
                ? IgnavAnswer.timeout(realCall)
                : IgnavAnswer.lost(realCall);
    }

    @SafeVarargs
    private static boolean hasCause(Throwable failure, Class<? extends Throwable>... types) {
        for (Throwable current = failure; current != null; current = current.getCause()) {
            for (Class<? extends Throwable> type : types) {
                if (type.isInstance(current)) {
                    return true;
                }
            }
        }
        return false;
    }
}
