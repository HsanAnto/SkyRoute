package com.skyroute.search.adapters.out.http;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.skyroute.search.application.ProviderUnavailableException;
import com.skyroute.search.application.StubSearchRequest;
import com.skyroute.search.domain.StubOffer;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import java.io.IOException;
import java.io.InputStream;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

/** The C2 client against WireMock: mapping, error answers, timeout, refused connection, failed-hop observation. */
class IgnavProviderClientTest {

    private static final WireMockServer ADAPTER = new WireMockServer(options().dynamicPort());
    private static final StubSearchRequest REQUEST =
            new StubSearchRequest("BOG", "MAD", LocalDate.of(2027, 1, 20), null, 1, 0, 0, "ECONOMY", "USD");

    private final List<Observation.Context> failedObservations = new CopyOnWriteArrayList<>();
    private ObservationRegistry observations;

    @BeforeAll
    static void startAdapter() {
        ADAPTER.start();
    }

    @AfterAll
    static void stopAdapter() {
        ADAPTER.stop();
    }

    @BeforeEach
    void setUp() {
        ADAPTER.resetAll();
        failedObservations.clear();
        observations = ObservationRegistry.create();
        observations.observationConfig().observationHandler(new ObservationHandler<>() {
            @Override
            public void onError(Observation.Context context) {
                failedObservations.add(context);
            }

            @Override
            public boolean supportsContext(Observation.Context context) {
                return true;
            }
        });
    }

    private IgnavProviderClient clientFor(String baseUrl) {
        return new IgnavProviderClient(
                RestClient.builder(), URI.create(baseUrl), Duration.ofSeconds(3), Duration.ofSeconds(1), observations);
    }

    @Test
    void mapsTheC2AnswerToStubOffers() throws IOException {
        ADAPTER.stubFor(post(urlEqualTo(IgnavProviderClient.SEARCH_PATH))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(fixture())));

        List<StubOffer> offers = clientFor(ADAPTER.baseUrl()).search(REQUEST);

        assertThat(offers).extracting(StubOffer::offerId).containsExactly("stub_ign-001", "stub_ign-002");
        assertThat(offers.getFirst().price().amountAsString()).isEqualTo("1000.00");
        assertThat(failedObservations).isEmpty();
    }

    @Test
    void anErrorAnswerIsAFailedHop() {
        ADAPTER.stubFor(post(urlEqualTo(IgnavProviderClient.SEARCH_PATH))
                .willReturn(aResponse().withStatus(502)));

        assertThatThrownBy(() -> clientFor(ADAPTER.baseUrl()).search(REQUEST))
                .isInstanceOfSatisfying(
                        ProviderUnavailableException.class,
                        e -> assertThat(e.reason()).isEqualTo(ProviderUnavailableException.Reason.ERROR));
        assertThat(failedObservations)
                .singleElement()
                .satisfies(context -> assertThat(context.getName()).isEqualTo(IgnavProviderClient.OBSERVATION));
    }

    @Test
    void aSlowAdapterTimesOutWithinTheThreeSecondBudget() throws IOException {
        ADAPTER.stubFor(post(urlEqualTo(IgnavProviderClient.SEARCH_PATH))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withFixedDelay(3_500)
                        .withHeader("Content-Type", "application/json")
                        .withBody(fixture())));

        long started = System.nanoTime();
        assertThatThrownBy(() -> clientFor(ADAPTER.baseUrl()).search(REQUEST))
                .isInstanceOfSatisfying(
                        ProviderUnavailableException.class,
                        e -> assertThat(e.reason()).isEqualTo(ProviderUnavailableException.Reason.TIMEOUT));

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(3_500));
        assertThat(failedObservations).hasSize(1);
    }

    @Test
    void aRefusedConnectionIsAFailedHop() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }

        assertThatThrownBy(() -> clientFor("http://127.0.0.1:" + closedPort).search(REQUEST))
                .isInstanceOfSatisfying(
                        ProviderUnavailableException.class,
                        e -> assertThat(e.reason()).isEqualTo(ProviderUnavailableException.Reason.ERROR));
        assertThat(failedObservations).hasSize(1);
    }

    private static String fixture() throws IOException {
        try (InputStream in = IgnavProviderClientTest.class.getResourceAsStream("/adapter/ignav-two-offers.json")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
