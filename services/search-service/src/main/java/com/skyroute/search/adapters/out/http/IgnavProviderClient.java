package com.skyroute.search.adapters.out.http;

import com.skyroute.search.application.ProviderSearchPort;
import com.skyroute.search.application.ProviderUnavailableException;
import com.skyroute.search.application.ProviderUnavailableException.Reason;
import com.skyroute.search.application.StubSearchRequest;
import com.skyroute.search.domain.Money;
import com.skyroute.search.domain.ProviderStatus;
import com.skyroute.search.domain.Segment;
import com.skyroute.search.domain.Slice;
import com.skyroute.search.domain.StubOffer;
import io.micrometer.common.KeyValue;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Calls provider-ignav over C2 ({@code POST /internal/v1/offers/search}) with a 3 s total-time budget, connect
 * included (1 s for connect alone). Forwards {@code X-Correlation-Id}; the instrumented {@link RestClient.Builder}
 * adds the W3C trace context. Every failure (connection, error answer, malformed answer, timeout) becomes a
 * {@link ProviderUnavailableException}, and the hop is recorded as a failed observation so its span is an error
 * (BR3.4, NFR16.2).
 */
public class IgnavProviderClient implements ProviderSearchPort {

    static final String SEARCH_PATH = "/internal/v1/offers/search";
    static final String OBSERVATION = "skyroute.provider.call";
    private static final String CORRELATION_HEADER = "X-Correlation-Id";
    private static final String CORRELATION_LOG_KEY = "correlationId";
    private static final String NO_PROVIDER_AVAILABLE = "/problems/no-provider-available";

    private static final Logger log = LoggerFactory.getLogger(IgnavProviderClient.class);

    private final RestClient restClient;
    private final ObservationRegistry observations;

    public IgnavProviderClient(
            RestClient.Builder builder,
            URI baseUrl,
            Duration timeout,
            Duration connectTimeout,
            ObservationRegistry observations) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        // The JDK request timeout runs from sending the request until the response arrives, connect included.
        requestFactory.setReadTimeout(timeout);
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
        this.observations = observations;
    }

    @Override
    public List<StubOffer> search(StubSearchRequest request) {
        Observation observation = Observation.createNotStarted(OBSERVATION, observations)
                .contextualName("provider IGNAV search")
                .lowCardinalityKeyValue("provider", ProviderStatus.IGNAV);
        return observation.observe(() -> {
            try {
                return toOffers(call(request));
            } catch (ProviderUnavailableException e) {
                observation.highCardinalityKeyValue(KeyValue.of("problem.type", NO_PROVIDER_AVAILABLE));
                observation.lowCardinalityKeyValue("outcome", e.reason().name());
                log.warn("Provider IGNAV failed ({}): {}", e.reason(), e.getMessage());
                throw e;
            }
        });
    }

    private ProviderContract.ProviderSearchResult call(StubSearchRequest request) {
        try {
            ProviderContract.ProviderSearchResult result = restClient
                    .post()
                    .uri(SEARCH_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(toProviderRequest(request))
                    .retrieve()
                    .body(ProviderContract.ProviderSearchResult.class);
            if (result == null) {
                throw failure(Reason.ERROR, "empty answer", null);
            }
            return result;
        } catch (RestClientResponseException e) {
            throw failure(Reason.ERROR, "answered " + e.getStatusCode().value(), e);
        } catch (ResourceAccessException e) {
            Reason reason = isTimeout(e) ? Reason.TIMEOUT : Reason.ERROR;
            throw failure(reason, reason == Reason.TIMEOUT ? "no answer within the budget" : "not reachable", e);
        } catch (RestClientException e) {
            throw failure(Reason.ERROR, "malformed answer", e);
        }
    }

    private static boolean isTimeout(Throwable e) {
        for (Throwable current = e; current != null; current = current.getCause()) {
            if (current instanceof HttpTimeoutException) {
                return true;
            }
        }
        return false;
    }

    private static ProviderContract.ProviderSearchRequest toProviderRequest(StubSearchRequest request) {
        return new ProviderContract.ProviderSearchRequest(
                request.origin(),
                request.destination(),
                request.departureDate().toString(),
                request.returnDate() == null ? null : request.returnDate().toString(),
                new ProviderContract.Passengers(request.adults(), request.children(), request.infants()),
                request.cabin(),
                request.currency());
    }

    private static List<StubOffer> toOffers(ProviderContract.ProviderSearchResult result) {
        if (result.offers() == null) {
            throw failure(Reason.ERROR, "answer without offers", null);
        }
        try {
            return result.offers().stream().map(IgnavProviderClient::toOffer).toList();
        } catch (IllegalArgumentException | NullPointerException e) {
            throw failure(Reason.ERROR, "malformed offer: " + e.getMessage(), e);
        }
    }

    private static StubOffer toOffer(ProviderContract.ProviderOffer offer) {
        if (offer.price() == null || offer.slices() == null || offer.slices().isEmpty()) {
            throw new IllegalArgumentException("offer without price or slices");
        }
        ProviderContract.Slice slice = offer.slices().getFirst();
        List<Segment> segments = slice.segments().stream()
                .map(segment -> new Segment(
                        segment.carrier(),
                        segment.carrierName(),
                        segment.flightNumber(),
                        segment.origin(),
                        segment.destination(),
                        segment.departure(),
                        segment.arrival(),
                        segment.aircraft()))
                .toList();
        Slice domainSlice =
                new Slice(slice.origin(), slice.destination(), slice.durationMinutes(), slice.stops(), segments);
        return StubOffer.fromProvider(
                offer.providerOfferId(),
                Money.of(offer.price().amount(), offer.price().currency()),
                offer.bookingLink(),
                domainSlice);
    }

    private static ProviderUnavailableException failure(Reason reason, String message, Throwable cause) {
        return new ProviderUnavailableException(ProviderStatus.IGNAV, reason, message, cause);
    }
}
