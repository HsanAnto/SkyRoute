package com.skyroute.ignav.adapters.out.http;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import com.skyroute.ignav.application.IgnavAnswer;
import com.skyroute.ignav.application.IgnavAnswer.End;
import com.skyroute.ignav.application.IgnavCode;
import com.skyroute.ignav.application.LinkOptions;
import com.skyroute.ignav.application.ProviderSearchQuery;
import com.skyroute.ignav.contract.IgnavSpecification;
import com.skyroute.ignav.domain.ApiKey;
import com.skyroute.ignav.domain.BookingToken;
import com.skyroute.ignav.domain.IgnavTarget;
import com.skyroute.ignav.domain.Itinerary;
import com.skyroute.ignav.domain.LinkCandidate;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The client against WireMock only, never the real Ignav. "Real" is a client built with an invented key. */
class IgnavClientTest {

    private static final String KEY = "invented-key-marker";
    private static final BookingToken TOKEN = new BookingToken("token-1");
    private static final Duration LONG = Duration.ofSeconds(5);

    private static final WireMockServer IGNAV = new WireMockServer(options().dynamicPort());
    private static final ExecutorService EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    @BeforeAll
    static void startIgnav() {
        IGNAV.start();
    }

    @AfterAll
    static void stopIgnav() {
        IGNAV.stop();
        EXECUTOR.shutdownNow();
    }

    @BeforeEach
    void reset() {
        IGNAV.resetAll();
    }

    // ---- requests

    @Test
    void aOneWaySearchSendsTheFieldsOfIgnavAndNothingElse() {
        answers(okJson(IgnavJson.fares()));

        standIn().search(query(null, 2, 1, 1, "PREMIUM_ECONOMY", "EUR"), Function.identity());

        LoggedRequest request = onlyRequest();
        assertThat(request.getUrl()).isEqualTo("/api/fares/one-way");
        assertThat(IgnavSpecification.validate("OneWayRequest", request.getBodyAsString()))
                .isEmpty();
        assertThat(json(request)).isEqualTo(json("""
                {"origin":"BOG","destination":"MAD","departure_date":"2027-01-20","adults":2,"children":1,\
                "infants_on_lap":1,"cabin_class":"premium_economy","allow_third_party":false,"market":"ES"}"""));
    }

    @Test
    void aRoundTripUsesItsOwnPathAndTheReturnDate() {
        answers(okJson(IgnavJson.fares()));

        client(standInTarget(), true, LONG, LONG)
                .search(query(LocalDate.of(2027, 2, 1), 1, 0, 0, "ECONOMY", "COP"), Function.identity());

        LoggedRequest request = onlyRequest();
        assertThat(request.getUrl()).isEqualTo("/api/fares/round-trip");
        assertThat(IgnavSpecification.validate("RoundTripRequest", request.getBodyAsString()))
                .isEmpty();
        assertThat(json(request).path("return_date").stringValue()).isEqualTo("2027-02-01");
        assertThat(json(request).path("market").stringValue()).isEqualTo("CO");
        assertThat(json(request).path("allow_third_party").booleanValue()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"ECONOMY, economy", "PREMIUM_ECONOMY, premium_economy", "BUSINESS, business", "FIRST, first"})
    void everyCabinHasTheNameIgnavUses(String cabin, String sent) {
        answers(okJson(IgnavJson.fares()));

        standIn().search(query(null, 1, 0, 0, cabin, null), Function.identity());

        assertThat(json(onlyRequest()).path("cabin_class").stringValue()).isEqualTo(sent);
        assertThat(json(onlyRequest()).path("market").stringValue()).isEqualTo("US");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aLinkLookupSendsTheTokenAndTheAgencySetting(boolean includeAgencies) {
        answers(okJson(IgnavJson.links()));

        client(standInTarget(), includeAgencies, LONG, LONG).bookingLinks(TOKEN);

        LoggedRequest request = onlyRequest();
        assertThat(request.getUrl()).isEqualTo("/api/fares/booking-links");
        assertThat(IgnavSpecification.validate("BookingLinksRequest", request.getBodyAsString()))
                .isEmpty();
        assertThat(json(request))
                .isEqualTo(json("{\"ignav_id\":\"token-1\",\"allow_third_party\":" + includeAgencies + "}"));
    }

    @Test
    void theStandInReceivesNoKeyAndNoneOfOurHeaders() {
        answers(okJson(IgnavJson.fares()));

        standIn().search(QUERY, Function.identity());

        assertThat(onlyRequest().getAllHeaderKeys())
                .extracting(String::toLowerCase)
                .doesNotContain("x-api-key", "x-correlation-id", "traceparent", "authorization");
    }

    @Test
    void onlyAClientBuiltAsRealSendsTheKeyOnBothOperations() {
        answers(okJson("{}"));

        real().search(QUERY, Function.identity());
        real().bookingLinks(TOKEN);

        assertThat(IGNAV.getAllServeEvents())
                .hasSize(2)
                .allSatisfy(event ->
                        assertThat(event.getRequest().getHeader("X-Api-Key")).isEqualTo(KEY));
    }

    // ---- answers

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readsEachItineraryWithItsExactValues(boolean realCall) {
        answers(okJson(IgnavJson.fares(IgnavJson.itinerary("t1", "1000.10"), IgnavJson.itinerary("t2", "7"))));

        IgnavAnswer<List<Itinerary>> answer = (realCall ? real() : standIn()).search(QUERY, Function.identity());

        assertThat(answer.end()).isEqualTo(End.CONTENT);
        assertThat(answer.realCall()).isEqualTo(realCall);
        assertThat(answer.content()).extracting(Itinerary::token).containsExactly("t1", "t2");
        Itinerary first = answer.content().getFirst();
        assertThat(first.amount()).isEqualTo("1000.10");
        assertThat(first.currency()).isEqualTo("USD");
        assertThat(first.cabin()).isEqualTo("economy");
        assertThat(first.inbound()).isNull();
        assertThat(first.outbound().durationMinutes()).isEqualTo(645);
        assertThat(first.outbound().flights())
                .containsExactly(new Itinerary.Flight(
                        "IB",
                        "Iberia",
                        "6586",
                        "BOG",
                        "MAD",
                        "2027-01-20T15:35:00",
                        "2027-01-21T08:20:00",
                        "2027-01-20T20:35:00Z",
                        "2027-01-21T07:20:00Z",
                        "Airbus A350"));
    }

    @Test
    void aValueOfTheWrongTypeCostsOnlyItsItinerary() {
        answers(okJson(IgnavJson.fares(
                "7",
                "{\"ignav_id\":5,\"price\":{\"amount\":\"12\"},\"outbound\":{\"segments\":[4]}}",
                IgnavJson.itinerary("t1", "1"))));

        List<Itinerary> itineraries =
                standIn().search(QUERY, Function.identity()).content();

        assertThat(itineraries).hasSize(3);
        assertThat(itineraries.get(0)).isNull();
        assertThat(itineraries.get(1).token()).isNull();
        assertThat(itineraries.get(1).amount()).isNull();
        assertThat(itineraries.get(2).token()).isEqualTo("t1");
    }

    @Test
    void readsEveryLinkWithTheDirectionsOfItsPurchase() {
        answers(okJson(IgnavJson.links(
                IgnavJson.purchase(
                        List.of("outbound", "inbound"),
                        IgnavJson.link("airline", "exact_flight", "10.5", "www.example.com/a"),
                        IgnavJson.link("third_party", "search_results", "9", "www.example.com/b")),
                IgnavJson.purchase(List.of("outbound"), "{\"provider_name\":\"X\",\"url\":\"www.example.com/c\"}"))));

        LinkOptions options = real().bookingLinks(TOKEN).content();

        assertThat(options.currency()).isEqualTo("USD");
        assertThat(options.links()).hasSize(3);
        LinkCandidate first = options.links().getFirst();
        assertThat(first.legs()).isEqualTo(Set.of(LinkCandidate.Direction.OUTBOUND, LinkCandidate.Direction.INBOUND));
        assertThat(first.seller()).isEqualTo(LinkCandidate.Seller.AIRLINE);
        assertThat(first.precision()).isEqualTo(LinkCandidate.Precision.EXACT_FLIGHT);
        assertThat(first.price().amountAsString()).isEqualTo("10.50");
        assertThat(first.address()).isEqualTo("www.example.com/a");
        assertThat(options.links().get(1).seller()).isEqualTo(LinkCandidate.Seller.AGENCY);
        LinkCandidate last = options.links().getLast();
        assertThat(last.seller()).isNull();
        assertThat(last.precision()).isNull();
        assertThat(last.price()).isNull();
        assertThat(last.legs()).containsExactly(LinkCandidate.Direction.OUTBOUND);
    }

    @ParameterizedTest
    @CsvSource({
        "404, route_not_found,      ROUTE_NOT_FOUND",
        "424, unsupported_search,   UNSUPPORTED_SEARCH",
        "404, itinerary_not_found,  ITINERARY_NOT_FOUND",
        "404, ignav_id_not_found,   IGNAV_ID_NOT_FOUND",
        "400, another_code,         UNKNOWN",
        "401, invalid_api_key,      UNKNOWN",
        "402, any,                  UNKNOWN",
        "403, any,                  UNKNOWN",
        "429, any,                  UNKNOWN",
        "500, any,                  UNKNOWN",
        "503, any,                  UNKNOWN"
    })
    void anErrorKeepsItsStatusAndOnlyACodeWeKnow(int status, String code, IgnavCode known) {
        answers(aResponse().withStatus(status).withBody(IgnavJson.error(code)));

        assertThat(real().search(QUERY, Function.identity())).isEqualTo(IgnavAnswer.error(true, status, known));
        assertThat(real().bookingLinks(TOKEN)).isEqualTo(IgnavAnswer.error(true, status, known));
        assertThat(IGNAV.getAllServeEvents()).as("one request for each call").hasSize(2);
    }

    @ParameterizedTest
    @MethodSource("unreadableErrors")
    void anErrorThatCannotBeReadKeepsItsStatus(String body) {
        answers(aResponse().withStatus(404).withBody(body));

        assertThat(real().bookingLinks(TOKEN)).isEqualTo(IgnavAnswer.error(true, 404, IgnavCode.UNKNOWN));
    }

    static Stream<String> unreadableErrors() {
        return Stream.of(
                "",
                "<html>",
                "{\"error\":\"ignav_id_not_found\"}",
                "{\"padding\":\"" + "x".repeat(17_000) + "\","
                        + IgnavJson.error("ignav_id_not_found").substring(1));
    }

    @ParameterizedTest
    @MethodSource("unreadableFares")
    void aSuccessWithContentThatCannotBeReadIsUnreadable(String body) {
        answers(okJson(body));

        assertThat(real().search(QUERY, Function.identity())).isEqualTo(IgnavAnswer.unreadable(true));
        assertThat(real().bookingLinks(TOKEN)).isEqualTo(IgnavAnswer.unreadable(true));
    }

    static Stream<String> unreadableFares() {
        String whole = IgnavJson.fares(IgnavJson.itinerary("t1", "1"));
        return Stream.of(
                "",
                "<html>",
                "[]",
                "{}",
                "{\"itineraries\":null,\"booking_options\":null}",
                "{\"itineraries\":{},\"booking_options\":{}}",
                whole.substring(0, whole.length() - 20),
                whole.substring(0, whole.indexOf("6586")),
                whole + "x");
    }

    @Test
    void anAnswerOfFiveMegabytesIsReadAndALargerOneIsNot() {
        String small = IgnavJson.fares(IgnavJson.itinerary("t1", "1"));
        String padding = " ".repeat(IgnavClient.MAX_ANSWER_BYTES - small.length());

        answers(okJson(padding + small));
        assertThat(real().search(QUERY, Function.identity()).content()).hasSize(1);

        answers(okJson(padding + " " + small));
        assertThat(real().search(QUERY, Function.identity())).isEqualTo(IgnavAnswer.unreadable(true));
    }

    /**
     * The rest of an answer over 5 MB is not waited for: this one would never end. Repeated, because a socket that is
     * closed only when the client next wakes up, up to 3 s later, is closed in time in most of the runs.
     */
    @RepeatedTest(20)
    void theConnectionIsClosedAsSoonAsTheAnswerIsTooLarge() throws Exception {
        CountDownLatch closed = new CountDownLatch(1);
        try (ServerSocket server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            EXECUTOR.submit(() -> {
                try (Socket socket = server.accept()) {
                    socket.getInputStream().read(new byte[64 * 1024]);
                    OutputStream output = socket.getOutputStream();
                    output.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n"
                            .getBytes(StandardCharsets.US_ASCII));
                    byte[] spaces = " ".repeat(64 * 1024).getBytes(StandardCharsets.US_ASCII);
                    while (true) {
                        output.write(spaces);
                    }
                } catch (IOException e) {
                    closed.countDown(); // only a closed connection ends the writing
                }
            });
            IgnavTarget target = new IgnavTarget(address(server), null, false);

            assertThat(client(target, false, LONG, LONG).search(QUERY, Function.identity()))
                    .isEqualTo(IgnavAnswer.unreadable(false));

            assertThat(closed.await(2, TimeUnit.SECONDS))
                    .as("the client closed the connection")
                    .isTrue();
        }
    }

    /** The server sends the second half only after the first itinerary was mapped. */
    @Test
    void theItinerariesAreMappedWhileTheAnswerArrives() throws Exception {
        String body = IgnavJson.fares(IgnavJson.itinerary("t1", "1"), IgnavJson.itinerary("t2", "2"));
        int half = body.indexOf("\"t2\"");
        CountDownLatch firstMapped = new CountDownLatch(1);

        try (ServerSocket server = halfAnswer(body, half, socket -> {
            assertThat(firstMapped.await(3, TimeUnit.SECONDS)).isTrue();
            socket.getOutputStream().write(body.substring(half).getBytes(StandardCharsets.UTF_8));
        })) {
            IgnavTarget target = new IgnavTarget(address(server), null, false);
            IgnavAnswer<List<String>> answer = client(target, false, LONG, LONG).search(QUERY, itinerary -> {
                firstMapped.countDown();
                return itinerary.token();
            });

            assertThat(answer.content()).containsExactly("t1", "t2");
        }
    }

    // ---- redirects, time limits and connections

    @ParameterizedTest
    @ValueSource(ints = {301, 302, 303, 307, 308})
    void aRedirectIsNotFollowed(int status) {
        answers(aResponse().withStatus(status).withHeader("Location", IGNAV.baseUrl() + "/elsewhere"));

        assertThat(real().search(QUERY, Function.identity()))
                .isEqualTo(IgnavAnswer.error(true, status, IgnavCode.UNKNOWN));
        assertThat(onlyRequest().getUrl()).isEqualTo("/api/fares/one-way");
    }

    @Test
    void noStatusWithinTheLimitOfEachOperationIsATimeout() {
        answers(okJson("{}").withFixedDelay(2_000));
        IgnavClient client = client(realTarget(), false, Duration.ofMillis(900), Duration.ofMillis(300));

        long search = millis(
                () -> assertThat(client.search(QUERY, Function.identity())).isEqualTo(IgnavAnswer.timeout(true)));
        long link = millis(() -> assertThat(client.bookingLinks(TOKEN)).isEqualTo(IgnavAnswer.timeout(true)));

        assertThat(search).isBetween(850L, 1_500L);
        assertThat(link).isBetween(250L, 850L);
    }

    @Test
    void aBodyThatIsNotCompleteWithinTheLimitIsUnreadable() {
        answers(okJson(IgnavJson.fares(IgnavJson.itinerary("t1", "1"))).withChunkedDribbleDelay(20, 4_000));
        IgnavClient client = client(realTarget(), false, Duration.ofMillis(600), Duration.ofMillis(600));

        long took = millis(
                () -> assertThat(client.search(QUERY, Function.identity())).isEqualTo(IgnavAnswer.unreadable(true)));

        assertThat(took).isBetween(550L, 1_500L);
    }

    @Test
    void anErrorBodyThatIsNotCompleteWithinTheLimitKeepsItsStatus() {
        answers(aResponse()
                .withStatus(404)
                .withBody(IgnavJson.error("ignav_id_not_found"))
                .withChunkedDribbleDelay(20, 4_000));

        assertThat(client(realTarget(), false, LONG, Duration.ofMillis(600)).bookingLinks(TOKEN))
                .isEqualTo(IgnavAnswer.error(true, 404, IgnavCode.UNKNOWN));
    }

    @Test
    void aRefusedConnectionOrAnUnknownHostIsUnreachable() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }

        for (String address : List.of("http://127.0.0.1:" + closedPort, "http://no-such-host.invalid")) {
            IgnavTarget target = new IgnavTarget(URI.create(address), ApiKey.of(KEY), true);
            assertThat(client(target, false, LONG, LONG).search(QUERY, Function.identity()))
                    .isEqualTo(IgnavAnswer.unreachable(true));
        }
    }

    /** A client may repeat a request on a connection that it used before; each call has a new one, so none is repeated. */
    @ParameterizedTest
    @EnumSource(
            value = Fault.class,
            names = {"EMPTY_RESPONSE", "CONNECTION_RESET_BY_PEER"})
    void aConnectionLostBeforeTheStatusWasSentAndIsNotRepeated(Fault fault) {
        IgnavClient client = real();
        answers(okJson(IgnavJson.fares()));
        client.search(QUERY, Function.identity());
        IGNAV.resetAll();
        answers(aResponse().withFault(fault));

        assertThat(client.search(QUERY, Function.identity())).isEqualTo(IgnavAnswer.lost(true));

        onlyRequest();
    }

    /** A connect timeout is a kind of timeout too, but Ignav received nothing. */
    @Test
    void aConnectTimeoutIsUnreachableAndNotATimeout() throws IOException {
        // A server whose queue of waiting connections is full answers no new connection.
        try (ServerSocket full = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            List<Socket> waiting = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                Socket socket = new Socket();
                waiting.add(socket);
                try {
                    socket.connect(full.getLocalSocketAddress(), 200);
                } catch (IOException e) {
                    break;
                }
            }
            IgnavTarget target = new IgnavTarget(address(full), ApiKey.of(KEY), true);

            assertThat(client(target, false, LONG, LONG).search(QUERY, Function.identity()))
                    .isEqualTo(IgnavAnswer.unreachable(true));
            for (Socket socket : waiting) {
                socket.close();
            }
        }
    }

    @Test
    void aConnectionLostInsideTheBodyIsUnreadable() throws Exception {
        String body = IgnavJson.fares(IgnavJson.itinerary("t1", "1"));

        try (ServerSocket server = halfAnswer(body, 100, socket -> Thread.sleep(200))) {
            IgnavTarget target = new IgnavTarget(address(server), ApiKey.of(KEY), true);

            assertThat(client(target, false, LONG, LONG).search(QUERY, Function.identity()))
                    .isEqualTo(IgnavAnswer.unreadable(true));
        }
    }

    // ---- helpers

    private static final ProviderSearchQuery QUERY = query(null, 1, 0, 0, "ECONOMY", "USD");

    private static ProviderSearchQuery query(
            LocalDate returnDate, int adults, int children, int infants, String cabin, String currency) {
        return new ProviderSearchQuery(
                "BOG", "MAD", LocalDate.of(2027, 1, 20), returnDate, adults, children, infants, cabin, currency);
    }

    private static void answers(ResponseDefinitionBuilder answer) {
        IGNAV.stubFor(any(anyUrl()).atPriority(10).willReturn(aResponse().withStatus(599)));
        for (String path : List.of("/api/fares/one-way", "/api/fares/round-trip", "/api/fares/booking-links")) {
            IGNAV.stubFor(post(urlEqualTo(path)).willReturn(answer));
        }
    }

    private interface Then {
        void run(Socket socket) throws Exception;
    }

    /** A server that answers one request with the first bytes of a body, does something, and closes the connection. */
    private static ServerSocket halfAnswer(String body, int sent, Then then) throws IOException {
        ServerSocket server = new ServerSocket(0);
        EXECUTOR.submit(() -> {
            try (Socket socket = server.accept()) {
                socket.getInputStream().read(new byte[8_192]);
                String head = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: " + body.length()
                        + "\r\n\r\n";
                socket.getOutputStream().write((head + body.substring(0, sent)).getBytes(StandardCharsets.UTF_8));
                socket.getOutputStream().flush();
                then.run(socket);
            }
            return null;
        });
        return server;
    }

    private static URI address(ServerSocket server) {
        return URI.create("http://127.0.0.1:" + server.getLocalPort());
    }

    private static LoggedRequest onlyRequest() {
        assertThat(IGNAV.getAllServeEvents()).hasSize(1);
        return IGNAV.getAllServeEvents().getFirst().getRequest();
    }

    private static IgnavTarget standInTarget() {
        return new IgnavTarget(URI.create(IGNAV.baseUrl()), null, false);
    }

    private static IgnavTarget realTarget() {
        return new IgnavTarget(URI.create(IGNAV.baseUrl()), ApiKey.of(KEY), true);
    }

    private static IgnavClient standIn() {
        return client(standInTarget(), false, LONG, LONG);
    }

    private static IgnavClient real() {
        return client(realTarget(), false, LONG, LONG);
    }

    private static IgnavClient client(
            IgnavTarget target, boolean includeAgencies, Duration searchTimeout, Duration linkTimeout) {
        return new IgnavClient(target, includeAgencies, searchTimeout, linkTimeout, Duration.ofMillis(200), EXECUTOR);
    }

    private static long millis(Runnable call) {
        long started = System.nanoTime();
        call.run();
        return Duration.ofNanos(System.nanoTime() - started).toMillis();
    }

    private static JsonNode json(LoggedRequest request) {
        return json(request.getBodyAsString());
    }

    private static JsonNode json(String text) {
        return new JsonMapper().readTree(text);
    }
}
