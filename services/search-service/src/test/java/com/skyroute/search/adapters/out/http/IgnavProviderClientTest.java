package com.skyroute.search.adapters.out.http;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static com.skyroute.search.domain.TestData.REQUEST;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import com.skyroute.search.application.CallAuthorization;
import com.skyroute.search.application.CallResult;
import com.skyroute.search.application.OutcomeReason;
import com.skyroute.search.application.ProviderAnswer;
import com.skyroute.search.application.ProviderSearchPort.CallPlace;
import com.skyroute.search.application.Reservation;
import com.skyroute.search.config.ContextExecutor;
import com.skyroute.search.contract.OpenApiContract;
import com.skyroute.search.domain.Cabin;
import com.skyroute.search.domain.Currency;
import com.skyroute.search.domain.Passengers;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderStatus;
import com.skyroute.search.domain.QuotaPeriods;
import com.skyroute.search.domain.RawOffer;
import com.skyroute.search.domain.SearchRequest;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.web.client.RestClient;

/** The C2 client against WireMock: what is sent, what is read, and how every kind of failure is classified. */
class IgnavProviderClientTest {

    private static final WireMockServer ADAPTER = new WireMockServer(options().dynamicPort());
    private static final CallAuthorization RESERVATION =
            new Reservation(Provider.IGNAV, QuotaPeriods.at(Instant.parse("2026-12-22T12:00:00Z")));
    private static final String OFFER = """
            {"providerOfferId":"ign-1","price":{"amount":"1000.00","currency":"USD"},"bookingType":"REDIRECT",\
            "slices":[{"origin":"BOG","destination":"MAD","durationMinutes":645,"segments":[]}]}""";

    private final ExecutorService executor = ContextExecutor.create();

    @BeforeAll
    static void startAdapter() {
        ADAPTER.start();
    }

    @AfterAll
    static void stopAdapter() {
        ADAPTER.stop();
    }

    @BeforeEach
    void reset() {
        ADAPTER.resetAll();
    }

    @AfterEach
    void clear() {
        MDC.clear();
        executor.shutdownNow();
    }

    @Test
    void readsTheOffersOfAnAnswer() throws IOException {
        answers(ok(fixture()));

        ProviderAnswer answer = search();

        assertThat(answer.status()).isEqualTo(ProviderStatus.OK);
        assertThat(answer.callResult()).isEqualTo(CallResult.SIMULATED);
        assertThat(answer.reason()).isNull();
        assertThat(answer.offers()).hasSize(2);
        RawOffer first = answer.offers().getFirst();
        assertThat(first.amount()).isEqualTo("1000.00");
        assertThat(first.currency()).isEqualTo("USD");
        assertThat(first.bookingType()).isEqualTo("REDIRECT");
        assertThat(first.slices().getFirst().durationMinutes()).isEqualTo(645);
        assertThat(first.slices().getFirst().segments().getFirst().departure()).isEqualTo("2027-01-20T15:35");
    }

    @Test
    void sendsTheSearchAsC2SaysWithThePreferredCurrencyAndTheCorrelationId() {
        answers(ok("{\"provider\":\"IGNAV\",\"realCall\":true,\"offers\":[]}"));
        MDC.put("correlationId", "0b0c7a52-6a5e-4a5e-9f0e-3f0f6f3f2a11");
        SearchRequest roundTrip = new SearchRequest(
                "BOG",
                "MAD",
                LocalDate.of(2027, 1, 21),
                LocalDate.of(2027, 2, 1),
                new Passengers(2, 1, 1),
                Cabin.BUSINESS,
                Currency.COP);

        assertThat(search(client(ADAPTER.baseUrl()), roundTrip).callResult()).isEqualTo(CallResult.SUCCESSFUL_REAL);

        ADAPTER.verify(
                1,
                postRequestedFor(urlEqualTo(IgnavProviderClient.SEARCH_PATH))
                        .withHeader("X-Correlation-Id", equalTo("0b0c7a52-6a5e-4a5e-9f0e-3f0f6f3f2a11"))
                        .withRequestBody(matchingJsonPath("$.returnDate", equalTo("2027-02-01")))
                        .withRequestBody(matchingJsonPath("$.passengers.children", equalTo("1")))
                        .withRequestBody(matchingJsonPath("$.preferredCurrency", equalTo("COP"))));
        String sent = ADAPTER.getAllServeEvents().getFirst().getRequest().getBodyAsString();
        assertThat(OpenApiContract.validate("provider-internal.yaml", "ProviderSearchRequest", sent))
                .isEmpty();
    }

    @Test
    void aOneWaySearchSendsNoReturnDate() {
        answers(ok("{\"provider\":\"IGNAV\",\"realCall\":false,\"offers\":[]}"));

        search();

        assertThat(ADAPTER.getAllServeEvents().getFirst().getRequest().getBodyAsString())
                .doesNotContain("returnDate");
    }

    @Test
    void valuesOfTheWrongTypeBecomeMissingAndDoNotSpoilTheOtherOffers() {
        answers(ok("""
                {"provider":"IGNAV","realCall":true,"offers":[
                  "text", null,
                  {"providerOfferId":7,"price":{"amount":1000.0,"currency":"USD"},"slices":{}},
                  {"providerOfferId":"x","price":"1000","slices":[{"durationMinutes":"645","segments":[{"carrier":1}]}]},
                  %s]}""".formatted(OFFER)));

        ProviderAnswer answer = search();

        assertThat(answer.status()).isEqualTo(ProviderStatus.OK);
        assertThat(answer.offers()).hasSize(5);
        assertThat(answer.offers().get(0)).isNull();
        assertThat(answer.offers().get(1)).isNull();
        assertThat(answer.offers().get(2).providerOfferId()).isNull();
        assertThat(answer.offers().get(2).amount()).isNull();
        assertThat(answer.offers().get(2).slices()).isNull();
        assertThat(answer.offers().get(3).slices().getFirst().durationMinutes()).isNull();
        assertThat(answer.offers()
                        .get(3)
                        .slices()
                        .getFirst()
                        .segments()
                        .getFirst()
                        .carrier())
                .isNull();
        assertThat(answer.offers().get(4).providerOfferId()).isEqualTo("ign-1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "\"realCall\":null,", "\"realCall\":\"false\","})
    void anAnswerThatDoesNotSayIfItWasRealKeepsItsOffersAndItsCount(String realCall) {
        answers(ok("{\"provider\":\"IGNAV\"," + realCall + "\"offers\":[" + OFFER + "]}"));

        ProviderAnswer answer = search();

        assertThat(answer.status()).isEqualTo(ProviderStatus.OK);
        assertThat(answer.callResult()).isEqualTo(CallResult.UNCERTAIN);
        assertThat(answer.offers()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(ints = {302, 400, 500, 502, 503})
    void anErrorAnswerIsAFailedCall(int status) {
        answers(aResponse().withStatus(status).withBody("internal text"));

        assertFailure(search(), CallResult.FAILED, ProviderStatus.ERROR, OutcomeReason.ERROR_ANSWER);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "not json",
                "[]",
                "null",
                "{}",
                "{\"provider\":\"IGNAV\",\"offers\":[",
                "{\"offers\":[]}",
                "{\"provider\":\"IGNAV\",\"realCall\":false,\"offers\":{}}"
            })
    void anUnreadableAnswerFailsAndKeepsItsCount(String body) {
        answers(ok(body));

        assertFailure(search(), CallResult.UNCERTAIN, ProviderStatus.ERROR, OutcomeReason.UNREADABLE);
    }

    @Test
    void anAnswerOfAnotherProviderFailsAndKeepsItsCount() {
        answers(ok("{\"provider\":\"SERPAPI\",\"realCall\":false,\"offers\":[" + OFFER + "]}"));

        assertFailure(search(), CallResult.UNCERTAIN, ProviderStatus.ERROR, OutcomeReason.OTHER_PROVIDER);
    }

    @Test
    void anAnswerOverFiveMegabytesIsAFailedCall() {
        String start = "{\"provider\":\"IGNAV\",\"realCall\":true,\"offers\":[],\"filler\":\"";
        int filler = IgnavProviderClient.MAX_ANSWER_BYTES - start.length() - 2;
        answers(ok(start + "x".repeat(filler) + "\"}"));
        assertThat(search().status()).isEqualTo(ProviderStatus.OK);

        answers(ok(start + "x".repeat(filler + 1) + "\"}"));
        assertFailure(search(), CallResult.FAILED, ProviderStatus.ERROR, OutcomeReason.TOO_LARGE);
    }

    @Test
    void anAnswerWhoseBodyIsTooSlowStopsAtTheTimeLimit() {
        answers(ok("{\"provider\":\"IGNAV\",\"realCall\":true,\"offers\":[]}").withChunkedDribbleDelay(10, 8_000));

        long started = System.nanoTime();
        ProviderAnswer answer = search();

        assertFailure(answer, CallResult.FAILED, ProviderStatus.TIMEOUT, OutcomeReason.TIMEOUT);
        assertThat(Duration.ofNanos(System.nanoTime() - started))
                .isBetween(Duration.ofMillis(2_900), Duration.ofMillis(3_300));
    }

    @Test
    void anAdapterThatNeverAnswersIsATimeout() {
        answers(ok("{}").withFixedDelay(5_000));

        assertFailure(search(), CallResult.FAILED, ProviderStatus.TIMEOUT, OutcomeReason.TIMEOUT);
    }

    @ParameterizedTest
    @EnumSource(
            value = Fault.class,
            names = {"EMPTY_RESPONSE", "CONNECTION_RESET_BY_PEER", "RANDOM_DATA_THEN_CLOSE"})
    void aConnectionLostAfterSendingIsAFailedCall(Fault fault) {
        answers(aResponse().withFault(fault));

        assertFailure(search(), CallResult.FAILED, ProviderStatus.ERROR, OutcomeReason.CONNECTION_LOST);
    }

    @Test
    void aRefusedConnectionWasNeverSent() throws IOException {
        int port;
        try (ServerSocket free = new ServerSocket(0)) {
            port = free.getLocalPort();
        }

        assertNeverSent("http://localhost:" + port);
    }

    @Test
    void anUnknownHostWasNeverSent() {
        assertNeverSent("http://provider-ignav.invalid:8091");
    }

    @Test
    void aConnectTimeoutWasNeverSentAndStopsAfterOneSecond() throws IOException {
        // A server whose queue of waiting connections is full answers no new connection.
        try (ServerSocket full = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            List<Socket> waiting = new ArrayList<>();
            fill(full, waiting);
            long started = System.nanoTime();

            assertNeverSent("http://127.0.0.1:" + full.getLocalPort());

            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(2_900));
            for (Socket socket : waiting) {
                socket.close();
            }
        }
    }

    @Test
    void thereAreFiftyPlacesAndAClosedOneIsFreeAgain() {
        IgnavProviderClient client = client(ADAPTER.baseUrl());
        List<CallPlace> places = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            places.add(client.takePlace().orElseThrow());
        }
        assertThat(client.takePlace()).isEmpty();

        places.getFirst().close();
        places.getFirst().close(); // closing twice frees one place only

        assertThat(client.takePlace()).isPresent();
        assertThat(client.takePlace()).isEmpty();
    }

    private static void fill(ServerSocket server, List<Socket> waiting) {
        for (int i = 0; i < 20; i++) {
            Socket socket = new Socket();
            try {
                socket.connect(new InetSocketAddress(server.getInetAddress(), server.getLocalPort()), 200);
                waiting.add(socket);
            } catch (IOException e) {
                return;
            }
        }
    }

    private void assertNeverSent(String baseUrl) {
        assertFailure(
                search(client(baseUrl), REQUEST),
                CallResult.NEVER_SENT,
                ProviderStatus.ERROR,
                OutcomeReason.NOT_REACHABLE);
    }

    private static void assertFailure(
            ProviderAnswer answer, CallResult result, ProviderStatus status, OutcomeReason reason) {
        assertThat(answer).isEqualTo(new ProviderAnswer(result, status, reason, List.of()));
    }

    private ProviderAnswer search() {
        return search(client(ADAPTER.baseUrl()), REQUEST);
    }

    private static ProviderAnswer search(IgnavProviderClient client, SearchRequest request) {
        try (CallPlace place = client.takePlace().orElseThrow()) {
            return place.search(request, RESERVATION);
        }
    }

    private IgnavProviderClient client(String baseUrl) {
        return new IgnavProviderClient(
                RestClient.builder(), URI.create(baseUrl), Duration.ofSeconds(3), Duration.ofSeconds(1), executor);
    }

    private static void answers(ResponseDefinitionBuilder answer) {
        ADAPTER.stubFor(post(urlEqualTo(IgnavProviderClient.SEARCH_PATH)).willReturn(answer));
    }

    private static ResponseDefinitionBuilder ok(String body) {
        return aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody(body);
    }

    private static String fixture() throws IOException {
        try (InputStream in = IgnavProviderClientTest.class.getResourceAsStream("/adapter/ignav-two-offers.json")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
