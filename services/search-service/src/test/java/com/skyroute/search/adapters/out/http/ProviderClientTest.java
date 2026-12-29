package com.skyroute.search.adapters.out.http;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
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
import com.skyroute.search.application.LinkLookup;
import com.skyroute.search.application.LiveCheck;
import com.skyroute.search.application.OutcomeReason;
import com.skyroute.search.application.ProviderAnswer;
import com.skyroute.search.application.ProviderSearchPort.CallPlace;
import com.skyroute.search.application.Reservation;
import com.skyroute.search.config.ContextExecutor;
import com.skyroute.search.contract.OpenApiContract;
import com.skyroute.search.domain.BookingLink;
import com.skyroute.search.domain.BookingToken;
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
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.web.client.RestClient;

/** The C2 client against WireMock: what is sent, what is read, and how every kind of failure is classified. */
class ProviderClientTest {

    private static final WireMockServer ADAPTER = new WireMockServer(options().dynamicPort());
    private static final CallAuthorization RESERVATION =
            new Reservation(Provider.IGNAV, QuotaPeriods.at(Instant.parse("2026-12-22T12:00:00Z")));
    private static final String OFFER = """
            {"providerOfferId":"ign-1","price":{"amount":"1000.00","currency":"USD"},"bookingType":"REDIRECT",\
            "slices":[{"origin":"BOG","destination":"MAD","durationMinutes":645,"segments":[]}]}""";

    private static final String LINK = "https://www.example.com/book";
    private static final BookingToken TOKEN = new BookingToken("marker-token-001");

    /** Shorter than the real ones, which WholeServiceTest measures. */
    private static final Duration SEARCH_LIMIT = Duration.ofMillis(1_500);

    private static final Duration LINK_LIMIT = Duration.ofMillis(800);
    private static final ProviderClient.Limits LIMITS = new ProviderClient.Limits(Duration.ofMillis(400), SEARCH_LIMIT);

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

        assertThat(search(client(ADAPTER.baseUrl()), roundTrip).callResult()).isEqualTo(CallResult.REAL);

        ADAPTER.verify(
                1,
                postRequestedFor(urlEqualTo(ProviderClient.SEARCH_PATH))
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
    @CsvSource({
        "302, FAILED, UNREADABLE",
        "400, FAILED, REFUSED",
        "404, FAILED, REFUSED",
        "500, UNCERTAIN, SERVER_ERROR",
        "502, UNCERTAIN, SERVER_ERROR",
        "503, UNCERTAIN, SERVER_ERROR"
    })
    void anErrorAnswerIsGivenBackOnlyWhenTheAdapterDidNotCall(int status, CallResult settled, OutcomeReason reason) {
        answers(aResponse().withStatus(status).withBody("internal text"));

        assertFailure(search(), settled, ProviderStatus.ERROR, reason);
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
                "{\"provider\":\"IGNAV\",\"realCall\":false,\"offers\":{}}",
                "{\"provider\":\"IGNAV\",\"realCall\":false,\"offers\":[]} more",
                "{\"provider\":7,\"offers\":[]}"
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
    void anAnswerMayHaveTwoMegabytesAndNotOneByteMore() {
        String start = "{\"provider\":\"IGNAV\",\"realCall\":true,\"offers\":[],\"filler\":\"";
        int filler = ProviderAnswerReader.MAX_SEARCH_BYTES - start.length() - 2;
        answers(ok(start + "x".repeat(filler) + "\"}"));
        assertThat(search().status()).isEqualTo(ProviderStatus.OK);

        answers(ok(start + "x".repeat(filler + 1) + "\"}"));
        assertFailure(search(), CallResult.UNCERTAIN, ProviderStatus.ERROR, OutcomeReason.TOO_LARGE);
    }

    @Test
    void anAnswerWhoseBodyIsTooSlowStopsAtTheTimeLimitAndKeepsItsCount() {
        answers(ok("{\"provider\":\"IGNAV\",\"realCall\":true,\"offers\":[]}").withChunkedDribbleDelay(10, 8_000));

        long started = System.nanoTime();
        ProviderAnswer answer = search();

        assertFailure(answer, CallResult.UNCERTAIN, ProviderStatus.TIMEOUT, OutcomeReason.TIMEOUT);
        assertThat(Duration.ofNanos(System.nanoTime() - started))
                .isBetween(SEARCH_LIMIT.minusMillis(100), SEARCH_LIMIT.plusMillis(300));
    }

    @Test
    void anAnswerThatBreaksOffAfterItsStatusKeepsItsCount() throws IOException {
        try (ServerSocket server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            executor.submit(() -> answerHalfOfTwo(server));
            String address = "http://127.0.0.1:" + server.getLocalPort();

            assertFailure(
                    search(client(address), REQUEST),
                    CallResult.UNCERTAIN,
                    ProviderStatus.ERROR,
                    OutcomeReason.CONNECTION_LOST);
            assertThat(link(address)).isEqualTo(LinkLookup.failed(CallResult.UNCERTAIN));
        }
    }

    /** Answers two requests with a status and a part of the body it announced, and closes the connection. */
    private static Void answerHalfOfTwo(ServerSocket server) throws IOException {
        for (int i = 0; i < 2; i++) {
            try (Socket socket = server.accept()) {
                byte[] request = new byte[64 * 1024];
                String read = "";
                // The body is one JSON object, so the request is complete with its closing brace.
                while (!read.endsWith("}")) {
                    int count = socket.getInputStream().read(request);
                    if (count < 0) {
                        break;
                    }
                    read += new String(request, 0, count, StandardCharsets.UTF_8);
                }
                socket.getOutputStream()
                        .write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 500\r\n\r\n"
                                        + "{\"provider\":\"IGNAV\",\"realCall\":true")
                                .getBytes(StandardCharsets.UTF_8));
            }
        }
        return null;
    }

    /** Nobody can read whether a 502 that never ends was a real call; a 400 never is one. */
    @ParameterizedTest
    @CsvSource({"200, UNCERTAIN", "502, UNCERTAIN", "400, FAILED"})
    void aLinkAnswerThatDoesNotEndInTimeKeepsItsCountWhenItMayHaveBeenCharged(int status, CallResult settled) {
        linkAnswers(aResponse()
                .withStatus(status)
                .withBody(linkAnswer("true", LINK))
                .withChunkedDribbleDelay(40, 8_000));

        assertThat(link()).isEqualTo(LinkLookup.failed(settled));
    }

    @Test
    void anAdapterThatNeverAnswersIsATimeoutThatStaysCounted() {
        answers(ok("{}").withFixedDelay(5_000));

        assertFailure(search(), CallResult.UNCERTAIN, ProviderStatus.TIMEOUT, OutcomeReason.TIMEOUT);
    }

    @ParameterizedTest
    @EnumSource(
            value = Fault.class,
            names = {"EMPTY_RESPONSE", "CONNECTION_RESET_BY_PEER", "RANDOM_DATA_THEN_CLOSE"})
    void aConnectionLostAfterSendingStaysCounted(Fault fault) {
        answers(aResponse().withFault(fault));

        assertFailure(search(), CallResult.UNCERTAIN, ProviderStatus.ERROR, OutcomeReason.CONNECTION_LOST);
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
    void aConnectTimeoutWasNeverSentAndStopsBeforeTheLimitOfTheCall() throws IOException {
        // A server whose queue of waiting connections is full answers no new connection.
        try (ServerSocket full = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            List<Socket> waiting = new ArrayList<>();
            fill(full, waiting);
            long started = System.nanoTime();

            assertNeverSent("http://127.0.0.1:" + full.getLocalPort());

            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(SEARCH_LIMIT);
            for (Socket socket : waiting) {
                socket.close();
            }
        }
    }

    @Test
    void thereAreFiftyPlacesAndAClosedOneIsFreeAgain() {
        ProviderClient client = client(ADAPTER.baseUrl());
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

    /**
     * The rest of an answer that is too large is not waited for: this one would never end. Repeated, because a socket that
     * is closed only when the client next wakes up, up to 3 s later, is closed in time in most of the runs.
     */
    @RepeatedTest(20)
    void theConnectionIsClosedAsSoonAsTheAnswerIsTooLarge() throws Exception {
        try (OpenServer server = new OpenServer(executor, output -> {
            output.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n{\"filler\":\""
                    .getBytes(StandardCharsets.US_ASCII));
            byte[] more = new byte[64 * 1024];
            Arrays.fill(more, (byte) 'x');
            while (true) {
                output.write(more);
            }
        })) {
            assertFailure(
                    search(client(server.address()), REQUEST),
                    CallResult.UNCERTAIN,
                    ProviderStatus.ERROR,
                    OutcomeReason.TOO_LARGE);

            server.awaitClosed();
        }
    }

    /** Closing one connection at once must not touch the calls beside it, whether they read an answer or still wait. */
    @RepeatedTest(5)
    void aTooLargeAnswerDisturbsNoOtherCall() throws Exception {
        answers(ok("{\"provider\":\"IGNAV\",\"realCall\":false,\"offers\":[" + OFFER + "]}")
                .withChunkedDribbleDelay(10, 600));
        liveAnswers(ok(OFFER).withFixedDelay(600));
        linkAnswers(ok(" ".repeat(ProviderAnswerReader.MAX_SEARCH_BYTES)));
        // Long limits: a slow start of the test is no disturbance.
        Duration limit = Duration.ofSeconds(10);
        ProviderClient client = new ProviderClient(
                Provider.IGNAV,
                RestClient.builder(),
                URI.create(ADAPTER.baseUrl()),
                new ProviderClient.Limits(limit, limit),
                executor);
        List<Future<ProviderAnswer>> searches = new ArrayList<>();
        List<Future<LiveCheck>> checks = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            searches.add(executor.submit(() -> {
                try (CallPlace place = client.takePlace().orElseThrow()) {
                    return place.search(REQUEST, RESERVATION, limit);
                }
            }));
            checks.add(executor.submit(() -> {
                try (CallPlace place = client.takePlace().orElseThrow()) {
                    return place.liveOffer("ign-1", new Passengers(2, 1, 0), RESERVATION, limit);
                }
            }));
        }

        for (int i = 0; i < 10; i++) {
            Thread.sleep(30);
            try (CallPlace place = client.takePlace().orElseThrow()) {
                assertThat(place.bookingLink(TOKEN, 1, RESERVATION, limit).callResult())
                        .isEqualTo(CallResult.UNCERTAIN);
            }
        }

        for (Future<ProviderAnswer> search : searches) {
            assertThat(search.get(15, TimeUnit.SECONDS).offers()).hasSize(1);
        }
        for (Future<LiveCheck> check : checks) {
            assertThat(check.get(15, TimeUnit.SECONDS).state()).isEqualTo(LiveCheck.State.FOUND);
        }
    }

    @Test
    void theFieldsOfAnAnswerCanComeInAnyOrder() {
        answers(ok("{\"offers\":[" + OFFER + "],\"more\":{\"offers\":[1]},\"realCall\":true,\"provider\":\"IGNAV\"}"));

        ProviderAnswer answer = search();

        assertThat(answer.callResult()).isEqualTo(CallResult.REAL);
        assertThat(answer.offers()).hasSize(1);
    }

    @Test
    void aRedirectIsNotFollowed() {
        answers(aResponse().withStatus(302).withHeader("Location", ADAPTER.baseUrl() + "/elsewhere"));

        search();

        assertThat(ADAPTER.getAllServeEvents()).hasSize(1);
    }

    // ---- a call that is no longer wanted is cancelled, so that its connection and its place at the adapter are free

    @ParameterizedTest
    @ValueSource(strings = {"", "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n{"})
    void aCallWhoseTimeIsOverIsCancelledAndItsConnectionClosed(String begun) throws Exception {
        try (OpenServer server =
                new OpenServer(executor, output -> output.write(begun.getBytes(StandardCharsets.US_ASCII)))) {
            assertFailure(
                    search(client(server.address()), REQUEST),
                    CallResult.UNCERTAIN,
                    ProviderStatus.TIMEOUT,
                    OutcomeReason.TIMEOUT);

            server.awaitClosed();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n{"})
    void aCallIsCancelledWhenTheThreadThatWaitsForItIsStopped(String begun) throws Exception {
        try (OpenServer server =
                new OpenServer(executor, output -> output.write(begun.getBytes(StandardCharsets.US_ASCII)))) {
            ProviderClient client = new ProviderClient(
                    Provider.IGNAV,
                    RestClient.builder(),
                    URI.create(server.address()),
                    new ProviderClient.Limits(Duration.ofSeconds(1), Duration.ofSeconds(30)),
                    executor);
            CompletableFuture<ProviderAnswer> answer = new CompletableFuture<>();
            AtomicBoolean stillStopped = new AtomicBoolean();
            Thread waiting = Thread.ofVirtual().start(() -> {
                try (CallPlace place = client.takePlace().orElseThrow()) {
                    answer.complete(place.search(REQUEST, RESERVATION, Duration.ofSeconds(30)));
                    stillStopped.set(Thread.currentThread().isInterrupted());
                }
            });
            server.awaitRequest();

            waiting.interrupt();

            assertFailure(
                    answer.get(2, TimeUnit.SECONDS), CallResult.UNCERTAIN, ProviderStatus.ERROR, OutcomeReason.STOPPED);
            waiting.join(Duration.ofSeconds(2));
            assertThat(stillStopped).isTrue();
            server.awaitClosed();
        }
    }

    // ---- the three sites

    @ParameterizedTest
    @EnumSource(Provider.class)
    void everySiteIsReadByTheSameRulesUnderItsOwnName(Provider provider) {
        ProviderClient client = client(provider, ADAPTER.baseUrl());
        answers(ok("{\"provider\":\"" + provider + "\",\"realCall\":false,\"offers\":[" + OFFER + "]}"));
        assertThat(search(client, REQUEST).offers()).hasSize(1);

        Provider other = provider == Provider.IGNAV ? Provider.SERPAPI : Provider.IGNAV;
        answers(ok("{\"provider\":\"" + other + "\",\"realCall\":false,\"offers\":[" + OFFER + "]}"));
        assertFailure(
                search(client, REQUEST), CallResult.UNCERTAIN, ProviderStatus.ERROR, OutcomeReason.OTHER_PROVIDER);
    }

    @Test
    void everySiteHasItsOwnPlacesSharedByItsThreeKindsOfCall() {
        ProviderClient air = client(Provider.SKYROUTE_AIR, ADAPTER.baseUrl());
        ProviderClient serpApi = client(Provider.SERPAPI, ADAPTER.baseUrl());
        for (int i = 0; i < 50; i++) {
            assertThat(air.takePlace()).isPresent();
        }

        assertThat(air.takePlace()).isEmpty();
        assertThat(serpApi.takePlace()).isPresent();
    }

    @Test
    void aLookupAtAnotherSiteIsReadUnderItsName() {
        linkAnswers(ok(linkAnswer("false", LINK).replace("IGNAV", "SERPAPI")));

        try (CallPlace place =
                client(Provider.SERPAPI, ADAPTER.baseUrl()).takePlace().orElseThrow()) {
            assertThat(place.bookingLink(TOKEN, 1, RESERVATION, LINK_LIMIT))
                    .isEqualTo(LinkLookup.found(CallResult.SIMULATED, new BookingLink(LINK)));
        }
    }

    // ---- live checks of SkyRoute Air (BR8.1, BR8.2)

    @Test
    void asksForOneOfferAsC2SaysWithTheCorrelationId() {
        liveAnswers(ok(OFFER));
        MDC.put("correlationId", "0b0c7a52-6a5e-4a5e-9f0e-3f0f6f3f2a11");

        LiveCheck found = live("ign-1");

        assertThat(found.state()).isEqualTo(LiveCheck.State.FOUND);
        assertThat(found.offer().amount()).isEqualTo("1000.00");
        ADAPTER.verify(
                1,
                getRequestedFor(urlEqualTo("/internal/v1/offers/ign-1?adults=2&children=1&infants=0"))
                        .withHeader("X-Correlation-Id", equalTo("0b0c7a52-6a5e-4a5e-9f0e-3f0f6f3f2a11")));
    }

    /** The domain refuses such an ID before it comes here; this is the second guard. */
    @Test
    void anOddIdStaysOnePartOfThePath() {
        live("../holds/x?a=b#c");

        assertThat(ADAPTER.getAllServeEvents().getFirst().getRequest().getUrl())
                .isEqualTo("/internal/v1/offers/..%2Fholds%2Fx%3Fa%3Db%23c?adults=2&children=1&infants=0");
    }

    @Test
    void anOfferThatIsNoLongerSoldIsGone() {
        liveAnswers(aResponse().withStatus(410).withBody("{\"type\":\"/problems/offer-unavailable\"}"));

        assertThat(live("ign-1")).isEqualTo(LiveCheck.gone());
    }

    @ParameterizedTest
    @ValueSource(ints = {302, 400, 404, 500, 502})
    void anyOtherStatusOfALiveCheckIsAFailure(int status) {
        liveAnswers(aResponse().withStatus(status).withBody(OFFER));

        assertThat(live("ign-1")).isEqualTo(LiveCheck.failed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not json", "[]", "null", "{\"providerOfferId\":"})
    void aLiveAnswerThatIsNotAnOfferIsAFailure(String body) {
        liveAnswers(ok(body));

        assertThat(live("ign-1")).isEqualTo(LiveCheck.failed());
    }

    @Test
    void aLiveAnswerMayHaveSixteenKilobytesAndNotOneByteMore() {
        String filler = "x".repeat(ProviderAnswerReader.MAX_SMALL_BYTES - OFFER.length() - 12);
        String largest = OFFER.substring(0, OFFER.length() - 1) + ",\"filler\":\"" + filler + "\"}";
        assertThat(largest).hasSize(ProviderAnswerReader.MAX_SMALL_BYTES);
        liveAnswers(ok(largest));
        assertThat(live("ign-1").state()).isEqualTo(LiveCheck.State.FOUND);

        liveAnswers(ok(largest + " "));
        assertThat(live("ign-1")).isEqualTo(LiveCheck.failed());
    }

    @Test
    void aSlowLiveCheckStopsAtItsLimitAndALostConnectionIsAFailure() {
        liveAnswers(ok(OFFER).withFixedDelay(5_000));
        long started = System.nanoTime();
        assertThat(live("ign-1")).isEqualTo(LiveCheck.failed());
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(LINK_LIMIT.plusMillis(300));

        liveAnswers(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER));
        assertThat(live("ign-1")).isEqualTo(LiveCheck.failed());
    }

    // ---- booking links: "Settling a link lookup" of the security design, one case for each row

    @Test
    void readsALinkAndSendsTheTokenAsC2SaysWithTheCorrelationId() {
        linkAnswers(ok(linkAnswer("true", LINK)));
        MDC.put("correlationId", "0b0c7a52-6a5e-4a5e-9f0e-3f0f6f3f2a11");

        LinkLookup found = link();

        assertThat(found).isEqualTo(LinkLookup.found(CallResult.REAL, new BookingLink(LINK)));
        ADAPTER.verify(
                1,
                postRequestedFor(urlEqualTo(ProviderClient.LINK_PATH))
                        .withHeader("X-Correlation-Id", equalTo("0b0c7a52-6a5e-4a5e-9f0e-3f0f6f3f2a11"))
                        .withRequestBody(matchingJsonPath("$.bookingToken", equalTo(TOKEN.value())))
                        .withRequestBody(matchingJsonPath("$.slices", equalTo("2"))));
        String sent = ADAPTER.getAllServeEvents().getFirst().getRequest().getBodyAsString();
        assertThat(OpenApiContract.validate("provider-internal.yaml", "BookingLinkRequest", sent))
                .isEmpty();
        assertThat(OpenApiContract.validate("provider-internal.yaml", "BookingLinkResult", linkAnswer("true", LINK)))
                .isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"true, REAL", "false, SIMULATED", "null, UNCERTAIN", "\"false\", UNCERTAIN"})
    void aLinkAndNoLinkAreSettledByWhatTheAdapterSaysAboutTheCall(String realCall, CallResult settled) {
        linkAnswers(ok(linkAnswer(realCall, LINK)));
        assertThat(link()).isEqualTo(LinkLookup.found(settled, new BookingLink(LINK)));

        linkAnswers(ok("{\"provider\":\"IGNAV\",\"realCall\":" + realCall + ",\"available\":false}"));
        assertThat(link()).isEqualTo(LinkLookup.none(settled));

        // A link that fails our check is a failed lookup, but the call was still made.
        linkAnswers(ok(linkAnswer(realCall, "http://www.example.com/book")));
        assertThat(link()).isEqualTo(LinkLookup.failed(settled));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "javascript:alert(1)",
                "https://user:secret@www.example.com/book",
                "www.example.com/book",
                "not a link"
            })
    void anUnsafeLinkIsNeverGiven(String unsafe) {
        linkAnswers(ok(linkAnswer("true", unsafe)));

        assertThat(link()).isEqualTo(LinkLookup.failed(CallResult.REAL));
    }

    @Test
    void aLinkMayHave2048CharactersAndNotOneMore() {
        String longest = LINK + "?q=" + "x".repeat(2048 - LINK.length() - 3);
        linkAnswers(ok(linkAnswer("true", longest)));
        assertThat(link().link().value()).hasSize(2048);

        linkAnswers(ok(linkAnswer("true", longest + "x")));
        assertThat(link()).isEqualTo(LinkLookup.failed(CallResult.REAL));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "not json",
                "{}",
                "{\"provider\":\"IGNAV\",\"realCall\":false}",
                "{\"provider\":\"IGNAV\",\"realCall\":false,\"available\":\"true\"}",
                "{\"provider\":\"SERPAPI\",\"realCall\":false,\"available\":false}"
            })
    void anUnreadableLinkAnswerFailsAndKeepsItsCount(String body) {
        linkAnswers(ok(body));

        assertThat(link()).isEqualTo(LinkLookup.failed(CallResult.UNCERTAIN));
    }

    @Test
    void aLinkAnswerThatIsTooLargeFailsAndKeepsItsCount() {
        linkAnswers(ok("{\"provider\":\"IGNAV\",\"realCall\":false,\"available\":false,\"filler\":\""
                + "x".repeat(ProviderAnswerReader.MAX_SMALL_BYTES)
                + "\"}"));

        assertThat(link()).isEqualTo(LinkLookup.failed(CallResult.UNCERTAIN));
    }

    @Test
    void aForgottenOfferWhoseAnswerDoesNotEndInTimeStaysCounted() {
        linkAnswers(aResponse()
                .withStatus(410)
                .withBody("{\"type\":\"/problems/offer-unavailable\"}")
                .withChunkedDribbleDelay(40, 8_000));

        assertThat(link()).isEqualTo(LinkLookup.failed(CallResult.UNCERTAIN));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {"{\"realCall\":true} | REAL", "{} | FAILED", "not json | UNCERTAIN", " | UNCERTAIN"})
    void anOfferTheProviderForgotIsGoneAndSettledByWhatTheAdapterSays(String body, CallResult settled) {
        linkAnswers(aResponse().withStatus(410).withBody(body));

        assertThat(link()).isEqualTo(LinkLookup.gone(settled));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "302 |                      | FAILED",
                "400 | {\"realCall\":true}  | FAILED",
                "500 | {\"realCall\":true}  | UNCERTAIN",
                "502 |                      | UNCERTAIN",
                "502 | {}                   | FAILED",
                "502 | {\"realCall\":false} | FAILED",
                "502 | {\"realCall\":\"true\"} | UNCERTAIN",
                "502 | not json             | UNCERTAIN",
                "502 | {\"realCall\":true}  | REAL"
            })
    void anErrorAnswerIsGivenBackUnlessItSaysThatTheCallWasReal(int status, String body, CallResult settled) {
        ResponseDefinitionBuilder error = aResponse().withStatus(status).withBody(body);

        linkAnswers(error);
        assertThat(link()).isEqualTo(LinkLookup.failed(settled));

        answers(error);
        OutcomeReason reason = status < 400
                ? OutcomeReason.UNREADABLE
                : status < 500 ? OutcomeReason.REFUSED : OutcomeReason.SERVER_ERROR;
        assertFailure(search(), settled, ProviderStatus.ERROR, reason);
    }

    @Test
    void aSlowLinkStopsAtItsOwnShorterLimit() {
        linkAnswers(ok(linkAnswer("true", LINK)).withFixedDelay(5_000));

        long started = System.nanoTime();
        assertThat(link()).isEqualTo(LinkLookup.failed(CallResult.UNCERTAIN));

        assertThat(Duration.ofNanos(System.nanoTime() - started))
                .isBetween(LINK_LIMIT.minusMillis(100), LINK_LIMIT.plusMillis(250));
    }

    @ParameterizedTest
    @EnumSource(
            value = Fault.class,
            names = {"EMPTY_RESPONSE", "CONNECTION_RESET_BY_PEER", "RANDOM_DATA_THEN_CLOSE"})
    void aConnectionLostDuringALookupStaysCounted(Fault fault) {
        linkAnswers(aResponse().withFault(fault));

        assertThat(link()).isEqualTo(LinkLookup.failed(CallResult.UNCERTAIN));
    }

    @Test
    void aLookupWhoseConnectionIsRefusedWasNeverSent() throws IOException {
        int port;
        try (ServerSocket free = new ServerSocket(0)) {
            port = free.getLocalPort();
        }

        assertThat(link("http://localhost:" + port)).isEqualTo(LinkLookup.failed(CallResult.NEVER_SENT));
    }

    private static String linkAnswer(String realCall, String link) {
        return "{\"provider\":\"IGNAV\",\"realCall\":" + realCall + ",\"available\":true,\"bookingLink\":\"" + link
                + "\"}";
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

    private static ProviderAnswer search(ProviderClient client, SearchRequest request) {
        try (CallPlace place = client.takePlace().orElseThrow()) {
            return place.search(request, RESERVATION, SEARCH_LIMIT);
        }
    }

    private ProviderClient client(String baseUrl) {
        return client(Provider.IGNAV, baseUrl);
    }

    private ProviderClient client(Provider provider, String baseUrl) {
        return new ProviderClient(provider, RestClient.builder(), URI.create(baseUrl), LIMITS, executor);
    }

    private static void answers(ResponseDefinitionBuilder answer) {
        ADAPTER.stubFor(post(urlEqualTo(ProviderClient.SEARCH_PATH)).willReturn(answer));
    }

    private static void liveAnswers(ResponseDefinitionBuilder answer) {
        ADAPTER.stubFor(get(anyUrl()).willReturn(answer));
    }

    private LiveCheck live(String providerOfferId) {
        try (CallPlace place =
                client(Provider.SKYROUTE_AIR, ADAPTER.baseUrl()).takePlace().orElseThrow()) {
            return place.liveOffer(providerOfferId, new Passengers(2, 1, 0), RESERVATION, LINK_LIMIT);
        }
    }

    private static void linkAnswers(ResponseDefinitionBuilder answer) {
        ADAPTER.stubFor(post(urlEqualTo(ProviderClient.LINK_PATH)).willReturn(answer));
    }

    private LinkLookup link() {
        return link(ADAPTER.baseUrl());
    }

    private LinkLookup link(String baseUrl) {
        try (CallPlace place = client(baseUrl).takePlace().orElseThrow()) {
            return place.bookingLink(TOKEN, 2, RESERVATION, LINK_LIMIT);
        }
    }

    private static ResponseDefinitionBuilder ok(String body) {
        return aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody(body);
    }

    private static String fixture() throws IOException {
        try (InputStream in = ProviderClientTest.class.getResourceAsStream("/adapter/ignav-two-offers.json")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
