package com.skyroute.ignav.adapters.out.http;

import com.skyroute.ignav.application.IgnavSearchPort;
import com.skyroute.ignav.application.IgnavUnavailableException;
import com.skyroute.ignav.application.ProviderSearchQuery;
import com.skyroute.ignav.domain.IgnavFlight;
import com.skyroute.ignav.domain.IgnavLeg;
import com.skyroute.ignav.domain.IgnavPrice;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Calls the Ignav search API (in phase 0 its WireMock stand-in) with a 2 s total-time budget, connect included (1 s
 * for connect alone), so the adapter's own answer stays inside search-service's 3 s budget. The API key header is
 * sent only when a key is configured; phase 0 needs none (NFR9.3).
 */
public class IgnavClient implements IgnavSearchPort {

    private final RestClient restClient;
    private final String searchPath;

    /**
     * @param builder the instrumented builder (client spans)
     * @param baseUrl Ignav base URL
     * @param searchPath path of the search operation
     * @param apiKeyHeader name of the key header
     * @param apiKey the key, or {@code null}/blank when none is configured
     * @param timeout total time for one call, connect included
     * @param connectTimeout connect time inside {@code timeout}
     */
    public IgnavClient(
            RestClient.Builder builder,
            URI baseUrl,
            String searchPath,
            String apiKeyHeader,
            String apiKey,
            Duration timeout,
            Duration connectTimeout) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        // The JDK request timeout runs from sending the request until the response arrives, connect included.
        requestFactory.setReadTimeout(timeout);
        RestClient.Builder configured =
                builder.clone().baseUrl(baseUrl.toString()).requestFactory(requestFactory);
        if (apiKey != null && !apiKey.isBlank()) {
            configured = configured.defaultHeader(apiKeyHeader, apiKey);
        }
        this.restClient = configured.build();
        this.searchPath = searchPath;
    }

    @Override
    public List<IgnavFlight> search(ProviderSearchQuery query) {
        IgnavApi.SearchResponse response;
        try {
            response = restClient
                    .post()
                    .uri(searchPath)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(toRequest(query))
                    .retrieve()
                    .body(IgnavApi.SearchResponse.class);
        } catch (RestClientException e) {
            throw new IgnavUnavailableException(describe(e), e);
        }
        if (response == null || response.flights() == null) {
            throw new IgnavUnavailableException("answer without flights", null);
        }
        return response.flights().stream().map(IgnavClient::toFlight).toList();
    }

    private static String describe(RestClientException e) {
        return e.getClass().getSimpleName();
    }

    private static IgnavApi.SearchRequest toRequest(ProviderSearchQuery query) {
        return new IgnavApi.SearchRequest(
                query.origin(),
                query.destination(),
                query.departureDate().toString(),
                query.returnDate() == null ? null : query.returnDate().toString(),
                query.adults(),
                query.children(),
                query.infants(),
                query.cabin(),
                query.preferredCurrency());
    }

    private static IgnavFlight toFlight(IgnavApi.Flight flight) {
        IgnavPrice price = flight.price() == null
                ? null
                : new IgnavPrice(flight.price().total(), flight.price().currency());
        List<IgnavLeg> legs = flight.legs() == null
                ? List.of()
                : flight.legs().stream()
                        .map(leg -> new IgnavLeg(
                                leg.airline(),
                                leg.airlineName(),
                                leg.flightNumber(),
                                leg.from(),
                                leg.to(),
                                leg.departure(),
                                leg.arrival(),
                                leg.aircraft()))
                        .toList();
        int duration = flight.durationMinutes() == null ? 0 : flight.durationMinutes();
        return new IgnavFlight(flight.id(), price, flight.deepLink(), duration, legs);
    }
}
