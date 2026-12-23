package com.skyroute.search.adapters.out.http;

import com.skyroute.search.application.CallAuthorization;
import com.skyroute.search.application.CallResult;
import com.skyroute.search.application.LinkLookup;
import com.skyroute.search.application.OutcomeReason;
import com.skyroute.search.application.ProviderAnswer;
import com.skyroute.search.application.ProviderSearchPort;
import com.skyroute.search.domain.BookingToken;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderStatus;
import com.skyroute.search.domain.RawOffer;
import com.skyroute.search.domain.SearchRequest;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Calls provider-ignav over C2, at most 50 calls at once. Searches and booking links have their own time limit, connect
 * and reading the answer included (NFR1.2, NFR1.5, NFR16.3). A call runs on its own virtual thread and is cancelled
 * when its time is over. This class is the place where phase 2 adds the retry and the circuit breaker.
 */
public class IgnavProviderClient implements ProviderSearchPort {

    static final String SEARCH_PATH = "/internal/v1/offers/search";
    static final String LINK_PATH = "/internal/v1/offers/booking-link";
    static final int MAX_CALLS = 50;
    static final int MAX_ANSWER_BYTES = 5 * 1024 * 1024;
    /** Enough for a link of 2048 characters and for any Problem Details. */
    static final int MAX_SMALL_ANSWER_BYTES = 16 * 1024;

    private static final String NAME = Provider.IGNAV.name();
    private static final String CORRELATION_HEADER = "X-Correlation-Id";
    private static final String CORRELATION_LOG_KEY = "correlationId";

    private static final Logger log = LoggerFactory.getLogger(IgnavProviderClient.class);

    /** One operation of C2 with its own time limit. */
    private record Operation(RestClient restClient, TimeLimiter timeLimiter) {}

    /**
     * The time limits of the calls.
     *
     * @param search longest time for a whole search
     * @param link longest time for looking up a whole booking link
     * @param connect longest time to connect, inside the other two
     */
    public record Limits(Duration search, Duration link, Duration connect) {}

    private final ExecutorService executor;
    private final Operation search;
    private final Operation link;
    private final JsonMapper json = JsonMapper.builder().build();
    private final Bulkhead places = Bulkhead.of(
            NAME,
            BulkheadConfig.custom()
                    .maxConcurrentCalls(MAX_CALLS)
                    .maxWaitDuration(Duration.ZERO)
                    .build());

    /**
     * @param builder the application's builder, which adds the trace headers and the span of the call
     * @param executor must carry the log context and the current span to the thread of the call
     */
    public IgnavProviderClient(RestClient.Builder builder, URI baseUrl, Limits limits, ExecutorService executor) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(limits.connect())
                .version(HttpClient.Version.HTTP_1_1)
                .build();
        this.executor = executor;
        this.search = operation(builder, baseUrl, httpClient, "search", limits.search());
        this.link = operation(builder, baseUrl, httpClient, "link", limits.link());
    }

    private static Operation operation(
            RestClient.Builder builder, URI baseUrl, HttpClient httpClient, String name, Duration timeBudget) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(timeBudget);
        RestClient restClient = builder.clone()
                .baseUrl(baseUrl.toString())
                .requestFactory(requestFactory)
                .requestInterceptor((request, body, execution) -> {
                    String correlationId = MDC.get(CORRELATION_LOG_KEY);
                    if (correlationId != null) {
                        request.getHeaders().set(CORRELATION_HEADER, correlationId);
                    }
                    return execution.execute(request, body);
                })
                .build();
        TimeLimiter timeLimiter = TimeLimiter.of(
                NAME + "-" + name,
                TimeLimiterConfig.custom()
                        .timeoutDuration(timeBudget)
                        .cancelRunningFuture(true)
                        .build());
        return new Operation(restClient, timeLimiter);
    }

    @Override
    public Optional<CallPlace> takePlace() {
        return places.tryAcquirePermission() ? Optional.of(new Place()) : Optional.empty();
    }

    private final class Place implements CallPlace {

        private final AtomicBoolean taken = new AtomicBoolean(true);

        @Override
        public ProviderAnswer search(SearchRequest request, CallAuthorization authorization) {
            Objects.requireNonNull(authorization, "authorization");
            return call(
                    search,
                    SEARCH_PATH,
                    ProviderContract.ProviderSearchRequest.of(request),
                    IgnavProviderClient.this::readSearch,
                    Function.identity());
        }

        @Override
        public LinkLookup bookingLink(BookingToken token, int slices, CallAuthorization authorization) {
            Objects.requireNonNull(authorization, "authorization");
            return call(
                    link,
                    LINK_PATH,
                    new ProviderContract.BookingLinkRequest(token.value(), slices),
                    IgnavProviderClient.this::readLink,
                    failure -> LinkLookup.failed(failure.callResult()));
        }

        @Override
        public void close() {
            if (taken.compareAndSet(true, false)) {
                places.releasePermission();
            }
        }
    }

    /** Turns a successful answer into a result. */
    @FunctionalInterface
    private interface Reader<T> {
        T read(ClientHttpResponse response, InputStream body) throws IOException;
    }

    @SuppressWarnings("java:S2221") // every failure must become an answer, so that the reservation is settled
    private <T> T call(
            Operation operation, String path, Object body, Reader<T> reader, Function<ProviderAnswer, T> onFailure) {
        AtomicInteger status = new AtomicInteger(); // 0 until a status arrives
        try {
            return operation
                    .timeLimiter()
                    .executeFutureSupplier(() -> executor.submit(() -> operation
                            .restClient()
                            .post()
                            .uri(path)
                            .contentType(MediaType.APPLICATION_JSON)
                            .accept(MediaType.APPLICATION_JSON)
                            .body(body)
                            .exchange((sent, response) -> {
                                status.set(response.getStatusCode().value());
                                // Closing the body here ends the connection, so the rest of a too large answer is not
                                // read.
                                try (InputStream answer = response.getBody()) {
                                    return reader.read(response, answer);
                                }
                            })));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return onFailure.apply(classify(e, status.get()));
        } catch (Exception e) {
            // Only the kind of failure: a message could repeat what was sent.
            log.debug("Call to {} failed: {}", NAME, e.getClass().getSimpleName());
            return onFailure.apply(classify(e, status.get()));
        }
    }

    /**
     * The order matters: a connect timeout is also a kind of timeout, but then nothing was sent.
     *
     * @param status the status that arrived before the failure, or 0
     */
    private static ProviderAnswer classify(Exception failure, int status) {
        if (hasCause(
                failure,
                ConnectException.class,
                UnknownHostException.class,
                UnresolvedAddressException.class,
                HttpConnectTimeoutException.class)) {
            return ProviderAnswer.failure(CallResult.NEVER_SENT, ProviderStatus.ERROR, OutcomeReason.NOT_REACHABLE);
        }
        CallResult result = refusedByTheAdapter(status) ? CallResult.FAILED : CallResult.UNCERTAIN;
        return hasCause(failure, TimeoutException.class, HttpTimeoutException.class)
                ? ProviderAnswer.failure(result, ProviderStatus.TIMEOUT, OutcomeReason.TIMEOUT)
                : ProviderAnswer.failure(result, ProviderStatus.ERROR, OutcomeReason.CONNECTION_LOST);
    }

    /**
     * With these statuses the adapter stopped before it called the provider. After any other end, a missing status
     * included, it may have sent the call, so the call stays counted, the safe side (ADR 0007).
     */
    private static boolean refusedByTheAdapter(int status) {
        return status >= 300 && status < 500 && status != HttpStatus.GONE.value();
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

    private ProviderAnswer readSearch(ClientHttpResponse response, InputStream body) throws IOException {
        if (!response.getStatusCode().is2xxSuccessful()) {
            return ProviderAnswer.failure(
                    failedCall(response.getStatusCode(), body), ProviderStatus.ERROR, OutcomeReason.ERROR_ANSWER);
        }
        byte[] bytes = body.readNBytes(MAX_ANSWER_BYTES + 1);
        if (bytes.length > MAX_ANSWER_BYTES) {
            return uncertain(OutcomeReason.TOO_LARGE);
        }
        JsonNode answer = parse(bytes);
        List<RawOffer> offers = ProviderContract.offers(answer.path("offers"));
        if (offers == null || !answer.path("provider").isString()) {
            return uncertain(OutcomeReason.UNREADABLE);
        }
        return isFromIgnav(answer)
                ? ProviderAnswer.success(successfulCall(answer), offers)
                : uncertain(OutcomeReason.OTHER_PROVIDER);
    }

    /** Every row of "Settling a link lookup" in the security design that has an answer. */
    private LinkLookup readLink(ClientHttpResponse response, InputStream body) throws IOException {
        HttpStatusCode status = response.getStatusCode();
        if (status.isSameCodeAs(HttpStatus.GONE)) {
            return LinkLookup.gone(failedCall(status, body));
        }
        if (!status.is2xxSuccessful()) {
            return LinkLookup.failed(failedCall(status, body));
        }
        JsonNode answer = parse(body.readNBytes(MAX_SMALL_ANSWER_BYTES + 1));
        JsonNode available = answer.path("available");
        if (!isFromIgnav(answer) || !available.isBoolean()) {
            return LinkLookup.failed(CallResult.UNCERTAIN);
        }
        CallResult call = successfulCall(answer);
        if (!available.booleanValue()) {
            return LinkLookup.none(call);
        }
        return ProviderContract.bookingLink(answer)
                .map(found -> LinkLookup.found(call, found))
                .orElseGet(() -> {
                    log.warn("booking link of {} refused: not a secure address", NAME);
                    return LinkLookup.failed(call);
                });
    }

    /**
     * A {@code 502} and a {@code 410} say whether a real call was sent. Any other server error comes from a fault of the
     * adapter, which can also happen after the call.
     */
    private CallResult failedCall(HttpStatusCode status, InputStream body) throws IOException {
        if (refusedByTheAdapter(status.value())) {
            return CallResult.FAILED;
        }
        if (!status.isSameCodeAs(HttpStatus.BAD_GATEWAY) && !status.isSameCodeAs(HttpStatus.GONE)) {
            return CallResult.UNCERTAIN;
        }
        JsonNode problem = parse(body.readNBytes(MAX_SMALL_ANSWER_BYTES + 1));
        JsonNode realCall = problem.path("realCall");
        if (!problem.isObject() || !(realCall.isMissingNode() || realCall.isBoolean())) {
            return CallResult.UNCERTAIN;
        }
        return realCall.booleanValue(false) ? CallResult.REAL : CallResult.FAILED;
    }

    private static CallResult successfulCall(JsonNode answer) {
        JsonNode realCall = answer.path("realCall");
        if (!realCall.isBoolean()) {
            return CallResult.UNCERTAIN;
        }
        return realCall.booleanValue() ? CallResult.REAL : CallResult.SIMULATED;
    }

    private static boolean isFromIgnav(JsonNode answer) {
        JsonNode provider = answer.path("provider");
        return provider.isString() && NAME.equals(provider.stringValue());
    }

    /** A body that is not JSON, or was cut because it is too large, reads as an answer without fields. */
    private JsonNode parse(byte[] body) {
        try {
            return json.readTree(body);
        } catch (JacksonException e) {
            return json.missingNode();
        }
    }

    private static ProviderAnswer uncertain(OutcomeReason reason) {
        return ProviderAnswer.failure(CallResult.UNCERTAIN, ProviderStatus.ERROR, reason);
    }
}
