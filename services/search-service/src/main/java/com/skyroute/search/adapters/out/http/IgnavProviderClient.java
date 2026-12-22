package com.skyroute.search.adapters.out.http;

import com.skyroute.search.application.CallAuthorization;
import com.skyroute.search.application.CallResult;
import com.skyroute.search.application.OutcomeReason;
import com.skyroute.search.application.ProviderAnswer;
import com.skyroute.search.application.ProviderSearchPort;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Calls provider-ignav over C2, at most 50 calls at once and 3 s each, connect and reading the answer included
 * (NFR1.2, NFR16.3). The call runs on its own virtual thread and is cancelled when the time is over. This class is
 * the place where phase 2 adds the retry and the circuit breaker.
 */
public class IgnavProviderClient implements ProviderSearchPort {

    static final String SEARCH_PATH = "/internal/v1/offers/search";
    static final int MAX_CALLS = 50;
    static final int MAX_ANSWER_BYTES = 5 * 1024 * 1024;

    private static final String NAME = Provider.IGNAV.name();
    private static final String CORRELATION_HEADER = "X-Correlation-Id";
    private static final String CORRELATION_LOG_KEY = "correlationId";

    private static final Logger log = LoggerFactory.getLogger(IgnavProviderClient.class);

    private final RestClient restClient;
    private final ExecutorService executor;
    private final TimeLimiter timeLimiter;
    private final JsonMapper json = JsonMapper.builder().build();
    private final Bulkhead places = Bulkhead.of(
            NAME,
            BulkheadConfig.custom()
                    .maxConcurrentCalls(MAX_CALLS)
                    .maxWaitDuration(Duration.ZERO)
                    .build());

    /**
     * @param builder the application's builder, which adds the trace headers and the span of the call
     * @param timeBudget longest time for the whole call
     * @param connectTimeout longest time to connect, inside {@code timeBudget}
     * @param executor must carry the log context and the current span to the thread of the call
     */
    public IgnavProviderClient(
            RestClient.Builder builder,
            URI baseUrl,
            Duration timeBudget,
            Duration connectTimeout,
            ExecutorService executor) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(timeBudget);
        this.restClient = builder.clone()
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
        this.executor = executor;
        this.timeLimiter = TimeLimiter.of(
                NAME,
                TimeLimiterConfig.custom()
                        .timeoutDuration(timeBudget)
                        .cancelRunningFuture(true)
                        .build());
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
            return call(request);
        }

        @Override
        public void close() {
            if (taken.compareAndSet(true, false)) {
                places.releasePermission();
            }
        }
    }

    @SuppressWarnings("java:S2221") // every failure must become an answer, so that the reservation is settled
    private ProviderAnswer call(SearchRequest request) {
        try {
            return timeLimiter.executeFutureSupplier(() -> executor.submit(() -> exchange(request)));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return failed(ProviderStatus.ERROR, OutcomeReason.CONNECTION_LOST);
        } catch (Exception e) {
            log.debug("Call to {} failed", NAME, e);
            return classify(e);
        }
    }

    /** The order matters: a connect timeout is also a kind of timeout, but then nothing was sent. */
    private static ProviderAnswer classify(Exception failure) {
        if (hasCause(
                failure,
                ConnectException.class,
                UnknownHostException.class,
                UnresolvedAddressException.class,
                HttpConnectTimeoutException.class)) {
            return ProviderAnswer.failure(CallResult.NEVER_SENT, ProviderStatus.ERROR, OutcomeReason.NOT_REACHABLE);
        }
        if (hasCause(failure, TimeoutException.class, HttpTimeoutException.class)) {
            return failed(ProviderStatus.TIMEOUT, OutcomeReason.TIMEOUT);
        }
        return failed(ProviderStatus.ERROR, OutcomeReason.CONNECTION_LOST);
    }

    private static ProviderAnswer failed(ProviderStatus status, OutcomeReason reason) {
        return ProviderAnswer.failure(CallResult.FAILED, status, reason);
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

    private ProviderAnswer exchange(SearchRequest request) {
        return restClient
                .post()
                .uri(SEARCH_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(ProviderContract.ProviderSearchRequest.of(request))
                .exchange((sent, response) -> read(response));
    }

    private ProviderAnswer read(ClientHttpResponse response) throws IOException {
        // Closing the body here ends the connection, so the rest of a too large answer is not read.
        try (InputStream body = response.getBody()) {
            if (!response.getStatusCode().is2xxSuccessful()) {
                return failed(ProviderStatus.ERROR, OutcomeReason.ERROR_ANSWER);
            }
            byte[] bytes = body.readNBytes(MAX_ANSWER_BYTES + 1);
            if (bytes.length > MAX_ANSWER_BYTES) {
                return failed(ProviderStatus.ERROR, OutcomeReason.TOO_LARGE);
            }
            return parse(bytes);
        }
    }

    private ProviderAnswer parse(byte[] body) {
        JsonNode answer;
        try {
            answer = json.readTree(body);
        } catch (JacksonException e) {
            return uncertain(OutcomeReason.UNREADABLE);
        }
        List<RawOffer> offers = ProviderContract.offers(answer.path("offers"));
        JsonNode provider = answer.path("provider");
        if (offers == null || !provider.isString()) {
            return uncertain(OutcomeReason.UNREADABLE);
        }
        if (!NAME.equals(provider.stringValue())) {
            return uncertain(OutcomeReason.OTHER_PROVIDER);
        }
        JsonNode realCall = answer.path("realCall");
        if (!realCall.isBoolean()) {
            return ProviderAnswer.success(CallResult.UNCERTAIN, offers);
        }
        return ProviderAnswer.success(
                realCall.booleanValue() ? CallResult.SUCCESSFUL_REAL : CallResult.SIMULATED, offers);
    }

    private static ProviderAnswer uncertain(OutcomeReason reason) {
        return ProviderAnswer.failure(CallResult.UNCERTAIN, ProviderStatus.ERROR, reason);
    }
}
