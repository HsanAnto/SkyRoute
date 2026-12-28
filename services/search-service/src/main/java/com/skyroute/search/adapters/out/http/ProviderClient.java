package com.skyroute.search.adapters.out.http;

import com.skyroute.search.adapters.out.http.ProviderAnswerReader.SearchAnswer;
import com.skyroute.search.adapters.out.http.ProviderAnswerReader.TooLargeException;
import com.skyroute.search.application.CallAuthorization;
import com.skyroute.search.application.CallResult;
import com.skyroute.search.application.LinkLookup;
import com.skyroute.search.application.LiveCheck;
import com.skyroute.search.application.OutcomeReason;
import com.skyroute.search.application.ProviderAnswer;
import com.skyroute.search.application.ProviderSearchPort;
import com.skyroute.search.domain.BookingToken;
import com.skyroute.search.domain.Passengers;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderStatus;
import com.skyroute.search.domain.SearchRequest;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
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

/**
 * Calls the adapter of one provider over C2, at most 50 calls at once: searches, booking links and live checks
 * together. The address is fixed at start and no answer can lead to another one. A call runs on its own virtual thread
 * and is cancelled when its time is over or when the thread that waits for it is stopped.
 *
 * <p>Each call has a connection of its own, which is closed when the call ends, however it ends. With one client for all
 * calls that cannot be done at once: closing an answer early only shuts down the sending side, and the socket stays open
 * until the thread of the client wakes up, up to 3 s later. Only {@link HttpClient#shutdownNow()} wakes it, and it ends
 * every call of its client.
 */
public class ProviderClient implements ProviderSearchPort {

    static final String SEARCH_PATH = "/internal/v1/offers/search";
    static final String LINK_PATH = "/internal/v1/offers/booking-link";
    static final String LIVE_PATH =
            "/internal/v1/offers/{providerOfferId}?adults={adults}&children={children}&infants={infants}";
    static final int MAX_CALLS = 50;

    private static final String CORRELATION_HEADER = "X-Correlation-Id";
    private static final String CORRELATION_LOG_KEY = "correlationId";

    private static final Logger log = LoggerFactory.getLogger(ProviderClient.class);

    /**
     * Second guards of the HTTP client; every call also brings its own limit.
     *
     * @param connect longest time to connect
     * @param answer longest time until the status arrives; at least the longest limit that a search, a link lookup or a
     *     live check of this site can bring, so that it never cuts one short
     */
    public record Limits(Duration connect, Duration answer) {}

    private final String name;
    private final Limits limits;
    /** Builds the requests; each call gives it a connection of its own. */
    private final RestClient restClient;

    private final ExecutorService executor;
    private final ProviderAnswerReader reader = new ProviderAnswerReader();
    private final Bulkhead places;

    /**
     * @param builder the application's builder, which adds the trace headers and the span of the call
     * @param executor must carry the log context and the current span to the thread of the call
     */
    public ProviderClient(
            Provider provider, RestClient.Builder builder, URI address, Limits limits, ExecutorService executor) {
        this.name = provider.name();
        this.limits = limits;
        this.executor = executor;
        this.places = Bulkhead.of(
                name,
                BulkheadConfig.custom()
                        .maxConcurrentCalls(MAX_CALLS)
                        .maxWaitDuration(Duration.ZERO)
                        .build());
        this.restClient = builder.clone()
                .baseUrl(address.toString())
                .observationConvention(new CallObservation())
                .requestInterceptor((request, body, execution) -> {
                    String correlationId = MDC.get(CORRELATION_LOG_KEY);
                    if (correlationId != null) {
                        request.getHeaders().set(CORRELATION_HEADER, correlationId);
                    }
                    return withoutTheAddress(() -> execution.execute(request, body));
                })
                .build();
    }

    private HttpClient newConnection() {
        return HttpClient.newBuilder()
                .connectTimeout(limits.connect())
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    private RestClient over(HttpClient connection) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(connection);
        requestFactory.setReadTimeout(limits.answer());
        return restClient.mutate().requestFactory(requestFactory).build();
    }

    @Override
    public Optional<CallPlace> takePlace() {
        return places.tryAcquirePermission() ? Optional.of(new Place()) : Optional.empty();
    }

    private final class Place implements CallPlace {

        private final AtomicBoolean taken = new AtomicBoolean(true);

        @Override
        public ProviderAnswer search(SearchRequest request, CallAuthorization authorization, Duration limit) {
            return call(
                    post(SEARCH_PATH, ProviderContract.ProviderSearchRequest.of(request)),
                    authorization,
                    limit,
                    ProviderClient.this::readSearch,
                    Function.identity());
        }

        @Override
        public LinkLookup bookingLink(BookingToken token, int slices, CallAuthorization authorization, Duration limit) {
            return call(
                    post(LINK_PATH, new ProviderContract.BookingLinkRequest(token.value(), slices)),
                    authorization,
                    limit,
                    ProviderClient.this::readLink,
                    failure -> LinkLookup.failed(failure.callResult()));
        }

        @Override
        public LiveCheck liveOffer(
                String providerOfferId, Passengers passengers, CallAuthorization authorization, Duration limit) {
            // The template writes the ID as one part of the path, whatever it holds.
            return call(
                    client -> client.get()
                            .uri(
                                    LIVE_PATH,
                                    providerOfferId,
                                    passengers.adults(),
                                    passengers.children(),
                                    passengers.infants()),
                    authorization,
                    limit,
                    ProviderClient.this::readLiveOffer,
                    failure -> LiveCheck.failed());
        }

        @Override
        public void close() {
            if (taken.compareAndSet(true, false)) {
                places.releasePermission();
            }
        }
    }

    /** Prepares a request on the connection of its call. */
    @FunctionalInterface
    private interface Request {
        RestClient.RequestHeadersSpec<?> on(RestClient client);
    }

    private static Request post(String path, Object body) {
        return client ->
                client.post().uri(path).contentType(MediaType.APPLICATION_JSON).body(body);
    }

    /** Turns an answer into a result. */
    @FunctionalInterface
    private interface Reader<T> {
        T read(ClientHttpResponse response, InputStream body) throws IOException;
    }

    private <T> T call(
            Request request,
            CallAuthorization authorization,
            Duration limit,
            Reader<T> read,
            Function<ProviderAnswer, T> onFailure) {
        Objects.requireNonNull(authorization, "authorization");
        AtomicInteger status = new AtomicInteger(); // 0 until a status arrives
        HttpClient connection = newConnection();
        try {
            Future<T> call = executor.submit(() -> request.on(over(connection))
                    .accept(MediaType.APPLICATION_JSON)
                    .exchange((sent, response) -> {
                        status.set(response.getStatusCode().value());
                        return withoutTheAddress(() -> {
                            // Closed here, because RestClient would first read the rest of a too large answer.
                            try (InputStream answer = response.getBody()) {
                                return read.read(response, answer);
                            }
                        });
                    }));
            return resultOf(call, limit, onFailure, status);
        } finally {
            connection.shutdownNow();
        }
    }

    @SuppressWarnings("java:S2221") // every failure of a call must become an answer, so that it is settled
    private <T> T resultOf(
            Future<T> call, Duration limit, Function<ProviderAnswer, T> onFailure, AtomicInteger status) {
        try {
            return TimeLimiter.of(
                            TimeLimiterConfig.custom().timeoutDuration(limit).build())
                    .executeFutureSupplier(() -> call);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return onFailure.apply(
                    ProviderAnswer.failure(CallResult.UNCERTAIN, ProviderStatus.ERROR, OutcomeReason.STOPPED));
        } catch (UncheckedIOException | TimeoutException e) {
            // Only the kind of failure: a message could repeat what was sent.
            log.debug("Call to {} failed: {}", name, rootOf(e).getClass().getSimpleName());
            return onFailure.apply(classify(e, status.get()));
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        } finally {
            // The time limiter cancels only when the time is over, not when this thread is stopped. After the end of
            // the call this changes nothing.
            call.cancel(true);
        }
    }

    @FunctionalInterface
    private interface Io<T> {
        T run() throws IOException;
    }

    /** RestClient puts the address into the message of an {@link IOException}, and from there into the span. */
    private static <T> T withoutTheAddress(Io<T> io) {
        try {
            return io.run();
        } catch (IOException e) {
            throw new UncheckedIOException(e.getClass().getSimpleName(), e);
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
        if (hasCause(failure, TooLargeException.class)) {
            return uncertain(OutcomeReason.TOO_LARGE);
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

    private static Throwable rootOf(Throwable failure) {
        Throwable root = failure;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        return root;
    }

    /** Every row of "Every end of a call" in the reliability design that has a status. */
    private ProviderAnswer readSearch(ClientHttpResponse response, InputStream body) throws IOException {
        HttpStatusCode status = response.getStatusCode();
        if (!status.is2xxSuccessful()) {
            return ProviderAnswer.failure(failedCall(status, body), ProviderStatus.ERROR, reasonOf(status));
        }
        SearchAnswer answer;
        try {
            answer = reader.search(body);
        } catch (JacksonException e) {
            return uncertain(OutcomeReason.UNREADABLE);
        }
        if (answer.offers() == null || answer.provider() == null) {
            return uncertain(OutcomeReason.UNREADABLE);
        }
        return name.equals(answer.provider())
                ? ProviderAnswer.success(successfulCall(answer.realCall()), answer.offers())
                : uncertain(OutcomeReason.OTHER_PROVIDER);
    }

    private static OutcomeReason reasonOf(HttpStatusCode status) {
        if (status.is5xxServerError()) {
            return OutcomeReason.SERVER_ERROR;
        }
        return status.is4xxClientError() ? OutcomeReason.REFUSED : OutcomeReason.UNREADABLE;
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
        JsonNode answer = reader.small(body);
        JsonNode provider = answer.path("provider");
        JsonNode available = answer.path("available");
        if (!provider.isString() || !name.equals(provider.stringValue()) || !available.isBoolean()) {
            return LinkLookup.failed(CallResult.UNCERTAIN);
        }
        CallResult call = successfulCall(ProviderContract.truth(answer, "realCall"));
        if (!available.booleanValue()) {
            return LinkLookup.none(call);
        }
        return ProviderContract.bookingLink(answer)
                .map(found -> LinkLookup.found(call, found))
                .orElseGet(() -> {
                    log.warn("booking link of {} refused: not a secure address", name);
                    return LinkLookup.failed(call);
                });
    }

    private LiveCheck readLiveOffer(ClientHttpResponse response, InputStream body) throws IOException {
        HttpStatusCode status = response.getStatusCode();
        if (status.isSameCodeAs(HttpStatus.GONE)) {
            return LiveCheck.gone();
        }
        JsonNode offer = status.is2xxSuccessful() ? reader.small(body) : null;
        return offer != null && offer.isObject() ? LiveCheck.found(ProviderContract.offer(offer)) : LiveCheck.failed();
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
        JsonNode problem = reader.small(body);
        JsonNode realCall = problem.path("realCall");
        if (!problem.isObject() || !(realCall.isMissingNode() || realCall.isBoolean())) {
            return CallResult.UNCERTAIN;
        }
        return realCall.booleanValue(false) ? CallResult.REAL : CallResult.FAILED;
    }

    private static CallResult successfulCall(Boolean realCall) {
        if (realCall == null) {
            return CallResult.UNCERTAIN;
        }
        return realCall ? CallResult.REAL : CallResult.SIMULATED;
    }

    private static ProviderAnswer uncertain(OutcomeReason reason) {
        return ProviderAnswer.failure(CallResult.UNCERTAIN, ProviderStatus.ERROR, reason);
    }
}
