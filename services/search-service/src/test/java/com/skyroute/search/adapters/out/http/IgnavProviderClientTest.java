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
import com.skyroute.search.application.LinkLookup;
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
import java.util.List;
import java.util.concurrent.ExecutorService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

    private static final String LINK = "https://www.example.com/book";
    private static final BookingToken TOKEN = new BookingToken("marker-token-001");

    /** Shorter than the real ones, which WholeServiceTest measures. */
    private static final IgnavProviderClient.Limits LIMITS =
            new IgnavProviderClient.Limits(Duration.ofMillis(1_500), Duration.ofMillis(800), Duration.ofMillis(400));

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
    @CsvSource({"302, FAILED", "400, FAILED", "500, UNCERTAIN", "502, UNCERTAIN", "503, UNCERTAIN"})
    void anErrorAnswerIsGivenBackOnlyWhenTheAdapterDidNotCall(int status, CallResult settled) {
        answers(aResponse().withStatus(status).withBody("internal text"));

        assertFailure(search(), settled, ProviderStatus.ERROR, OutcomeReason.ERROR_ANSWER);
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
    void anAnswerOverFiveMegabytesFailsAndKeepsItsCount() {
        String start = "{\"provider\":\"IGNAV\",\"realCall\":true,\"offers\":[],\"filler\":\"";
        int filler = IgnavProviderClient.MAX_ANSWER_BYTES - start.length() - 2;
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
                .isBetween(LIMITS.search().minusMillis(100), LIMITS.search().plusMillis(300));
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

            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(LIMITS.search());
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

    // ---- booking links: "Settling a link lookup" of the security design, one case for each row

    @Test
    void readsALinkAndSendsTheTokenAsC2SaysWithTheCorrelationId() {
        linkAnswers(ok(linkAnswer("true", LINK)));
        MDC.put("correlationId", "0b0c7a52-6a5e-4a5e-9f0e-3f0f6f3f2a11");

        LinkLookup found = link();

        assertThat(found).isEqualTo(LinkLookup.found(CallResult.REAL, new BookingLink(LINK)));
        ADAPTER.verify(
                1,
                postRequestedFor(urlEqualTo(IgnavProviderClient.LINK_PATH))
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
                + "x".repeat(IgnavProviderClient.MAX_SMALL_ANSWER_BYTES)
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
        assertFailure(search(), settled, ProviderStatus.ERROR, OutcomeReason.ERROR_ANSWER);
    }

    @Test
    void aSlowLinkStopsAtItsOwnShorterLimit() {
        linkAnswers(ok(linkAnswer("true", LINK)).withFixedDelay(5_000));

        long started = System.nanoTime();
        assertThat(link()).isEqualTo(LinkLookup.failed(CallResult.UNCERTAIN));

        assertThat(Duration.ofNanos(System.nanoTime() - started))
                .isBetween(LIMITS.link().minusMillis(100), LIMITS.link().plusMillis(250));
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

    private static ProviderAnswer search(IgnavProviderClient client, SearchRequest request) {
        try (CallPlace place = client.takePlace().orElseThrow()) {
            return place.search(request, RESERVATION);
        }
    }

    private IgnavProviderClient client(String baseUrl) {
        return new IgnavProviderClient(RestClient.builder(), URI.create(baseUrl), LIMITS, executor);
    }

    private static void answers(ResponseDefinitionBuilder answer) {
        ADAPTER.stubFor(post(urlEqualTo(IgnavProviderClient.SEARCH_PATH)).willReturn(answer));
    }

    private static void linkAnswers(ResponseDefinitionBuilder answer) {
        ADAPTER.stubFor(post(urlEqualTo(IgnavProviderClient.LINK_PATH)).willReturn(answer));
    }

    private LinkLookup link() {
        return link(ADAPTER.baseUrl());
    }

    private LinkLookup link(String baseUrl) {
        try (CallPlace place = client(baseUrl).takePlace().orElseThrow()) {
            return place.bookingLink(TOKEN, 2, RESERVATION);
        }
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
