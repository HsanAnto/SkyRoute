package com.skyroute.search.contract;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The stand-ins of the local stack for SerpApi and SkyRoute Air, read from their own files: every answer is valid
 * against C2 (NFR12.3), none is a real call, and Bogota to Barcelona has a flight that Ignav's stand-in has too. The
 * answers of the load test, for departures from Buenos Aires, are compared with those of Ignav's stand-in.
 */
class StandInFilesTest {

    /** Files of the load test are templates that WireMock fills in, so they are checked as it sends them. */
    private static final String TEMPLATE = "-load-";

    private static final Path STAND_INS = Path.of("..", "..", "infra", "docker-compose", "wiremock");
    private static final String SEARCH_PATH = "/internal/v1/offers/search";
    private static final String SCENARIO = "/__admin/scenarios/skyroute-air/state";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private static final WireMockServer IGNAV = standIn("ignav");
    private static final WireMockServer SERPAPI = standIn("serpapi");
    private static final WireMockServer SKYROUTE_AIR = standIn("skyroute-air");

    private static WireMockServer standIn(String folder) {
        return new WireMockServer(options()
                .dynamicPort()
                .usingFilesUnderDirectory(STAND_INS.resolve(folder).toString()));
    }

    @BeforeAll
    static void start() {
        IGNAV.start();
        SERPAPI.start();
        SKYROUTE_AIR.start();
    }

    @AfterAll
    static void stop() {
        IGNAV.stop();
        SERPAPI.stop();
        SKYROUTE_AIR.stop();
    }

    static Stream<Path> files() throws IOException {
        List<Path> files = new ArrayList<>();
        for (String folder : List.of("serpapi", "skyroute-air")) {
            try (Stream<Path> found = Files.list(STAND_INS.resolve(folder).resolve("__files"))) {
                files.addAll(found.toList());
            }
        }
        return files.stream().filter(file -> !file.getFileName().toString().contains(TEMPLATE));
    }

    @ParameterizedTest
    @MethodSource("files")
    void everyFileIsValidAgainstC2(Path file) throws IOException {
        String name = file.getFileName().toString();
        String schema = name.startsWith("offers-")
                ? "ProviderSearchResult"
                : name.startsWith("offer-") ? "ProviderOffer" : "Problem";

        assertThat(OpenApiContract.validate("provider-internal.yaml", schema, Files.readString(file)))
                .as(name)
                .isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"BCN, , 2, 1", "BCN, 2027-02-01, 2, 1", "MAD, , 0, 0", "SCL, 2027-02-01, 0, 0"})
    void fromBogotaOnlyBarcelonaHasOffers(String destination, String returnDate, int serpApi, int air) {
        JsonNode first = search(SERPAPI, destination, returnDate);
        JsonNode second = search(SKYROUTE_AIR, destination, returnDate);

        assertThat(first.path("offers")).hasSize(serpApi);
        assertThat(second.path("offers")).hasSize(air);
        assertThat(first.path("provider").asString()).isEqualTo("SERPAPI");
        assertThat(second.path("provider").asString()).isEqualTo("SKYROUTE_AIR");
        for (JsonNode answer : List.of(first, second)) {
            assertThat(answer.path("realCall").asBoolean(true)).isFalse();
            assertThat(answer.path("offers").valueStream())
                    .allSatisfy(offer -> assertThat(offer.path("slices")).hasSize(returnDate == null ? 1 : 2));
        }
    }

    /** Compared with the files of Ignav's stand-in, whose adapter puts the carrier before the number. */
    @ParameterizedTest
    @CsvSource({"fares-one-way.json, ", "fares-round-trip.json, 2027-02-01"})
    void theFirstOfferOfSerpApiHasTheFlightsOfIgnavsFirstOfferAtAnotherPrice(String fares, String returnDate)
            throws IOException {
        JsonNode ignav = JSON.readTree(Files.readString(
                        STAND_INS.resolve("ignav").resolve("__files").resolve(fares)))
                .path("itineraries")
                .path(0);
        JsonNode serpApi = search(SERPAPI, "BCN", returnDate)
                .path("offers")
                .valueStream()
                .toList()
                .getFirst();

        assertThat(serpApi.path("slices")
                        .valueStream()
                        .flatMap(slice -> slice.path("segments").valueStream()))
                .extracting(segment -> segment.path("flightNumber").asString() + " "
                        + segment.path("departure").asString() + " "
                        + segment.path("arrival").asString())
                .containsExactlyElementsOf(Stream.of("outbound", "inbound")
                        .flatMap(way -> ignav.path(way).path("segments").valueStream())
                        .map(segment -> segment.path("marketing_carrier_code").asString()
                                + segment.path("flight_number").asString() + " "
                                + segment.path("departure_time_local")
                                        .asString()
                                        .substring(0, 16) + " "
                                + segment.path("arrival_time_local").asString().substring(0, 16))
                        .toList());
        assertThat(serpApi.path("price").path("amount").asDecimal())
                .isNotEqualByComparingTo(ignav.path("price").path("amount").asDecimal());
    }

    @Test
    void everyOfferOfSerpApiHasALinkSoNoLookupIsNeeded() {
        assertThat(search(SERPAPI, "BCN", null).path("offers").valueStream())
                .allSatisfy(offer ->
                        assertThat(offer.path("bookingLink").asString()).startsWith("https://www.example.com/"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "2027-02-01"})
    void anOfferOfSkyRouteAirCanBeAskedLive(String returnDate) {
        JsonNode offer = search(SKYROUTE_AIR, "BCN", returnDate.isEmpty() ? null : returnDate)
                .path("offers")
                .path(0);
        String id = offer.path("providerOfferId").asString();
        assertThat(id).as("it becomes part of an address").matches("[A-Za-z0-9_-]{1,256}");

        HttpResponse<String> live = live(id);

        assertThat(live.statusCode()).isEqualTo(200);
        assertThat(JSON.readTree(live.body())).isEqualTo(offer);
    }

    /** BR9.2 asks every search of the load test for at least one flight that Ignav and SerpApi both sell. */
    @ParameterizedTest
    @CsvSource({"/api/fares/one-way, , 1, 3600", "/api/fares/round-trip, 2027-02-01, 2, 7600"})
    void fromBuenosAiresEachSiteHasFiftyOffersAndIgnavAndSerpApiShareTwenty(
            String fares, String returnDate, int directions, long ignavMillis) {
        long start = System.nanoTime();
        HttpResponse<String> answer = send(HttpRequest.newBuilder(URI.create(IGNAV.baseUrl() + fares))
                .header("Content-Type", "application/json")
                .POST(BodyPublishers.ofString("{\"origin\":\"EZE\",\"destination\":\"LIS\"}")));
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofMillis(ignavMillis));
        List<String> ignav = JSON.readTree(answer.body())
                .path("itineraries")
                .valueStream()
                .map(StandInFilesTest::flightsOfIgnav)
                .toList();
        List<String> serpApi = flights(search(SERPAPI, "EZE", "LIS", returnDate), directions);
        List<String> air = flights(search(SKYROUTE_AIR, "EZE", "LIS", returnDate), directions);

        for (List<String> site : List.of(ignav, serpApi, air)) {
            assertThat(site).hasSize(50).doesNotHaveDuplicates();
        }
        assertThat(serpApi.stream().filter(ignav::contains)).hasSize(20);
        assertThat(air).noneMatch(ignav::contains).noneMatch(serpApi::contains);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "2027-02-01"})
    void anOfferOfTheLoadTestCanBeAskedLive(String returnDate) {
        List<JsonNode> offers = search(SKYROUTE_AIR, "EZE", "LIS", returnDate.isEmpty() ? null : returnDate)
                .path("offers")
                .valueStream()
                .toList();

        for (JsonNode offer : List.of(offers.getFirst(), offers.getLast())) {
            HttpResponse<String> live = live(offer.path("providerOfferId").asString());

            assertThat(live.statusCode()).isEqualTo(200);
            assertThat(JSON.readTree(live.body())).isEqualTo(offer);
        }
    }

    @Test
    void anyOtherOfferOfSkyRouteAirIsNoLongerSold() {
        HttpResponse<String> live = live("something-else");

        assertThat(live.statusCode()).isEqualTo(410);
        assertThat(live.body()).contains("/problems/offer-unavailable");
    }

    @Test
    void skyRouteAirCanBeToldToFailAndToWorkAgain() {
        assertThat(state("failing")).isEqualTo(200);
        try {
            assertThat(live("stand-in-air-one-way-1").statusCode()).isEqualTo(500);
            assertThat(send(searchRequest(SKYROUTE_AIR, "BOG", "BCN", null)).statusCode())
                    .isEqualTo(500);
            assertThat(send(searchRequest(SKYROUTE_AIR, "EZE", "LIS", null)).statusCode())
                    .isEqualTo(500);
        } finally {
            assertThat(state("Started")).isEqualTo(200);
        }

        assertThat(live("stand-in-air-one-way-1").statusCode()).isEqualTo(200);
    }

    @Test
    void everyMappingUsesAFileThatExistsAndEveryFileIsUsed() throws IOException {
        for (String folder : List.of("serpapi", "skyroute-air")) {
            List<JsonNode> mappings = new ArrayList<>();
            for (String file : List.of("offers.json", "load-test.json")) {
                mappings.addAll(JSON.readTree(Files.readString(
                                STAND_INS.resolve(folder).resolve("mappings").resolve(file)))
                        .path("mappings")
                        .valueStream()
                        .toList());
            }
            Set<String> used = mappings.stream()
                    .map(mapping ->
                            mapping.path("response").path("bodyFileName").asString())
                    .collect(Collectors.toSet());
            try (Stream<Path> found = Files.list(STAND_INS.resolve(folder).resolve("__files"))) {
                assertThat(found.map(file -> file.getFileName().toString())).containsExactlyInAnyOrderElementsOf(used);
            }
        }
    }

    /** The flights of each offer, as the grouping compares them: airline and number, and departure to the minute. */
    private static List<String> flights(JsonNode answer, int directions) {
        assertThat(answer.path("realCall").asBoolean(true)).isFalse();
        return answer.path("offers")
                .valueStream()
                .peek(offer -> assertThat(offer.path("slices")).hasSize(directions))
                .map(offer -> offer.path("slices")
                        .valueStream()
                        .flatMap(slice -> slice.path("segments").valueStream())
                        .map(segment -> segment.path("flightNumber").asString() + " "
                                + segment.path("departure").asString())
                        .collect(Collectors.joining(", ")))
                .toList();
    }

    private static String flightsOfIgnav(JsonNode itinerary) {
        return Stream.of("outbound", "inbound")
                .flatMap(way -> itinerary.path(way).path("segments").valueStream())
                .map(segment -> segment.path("marketing_carrier_code").asString()
                        + segment.path("flight_number").asString() + " "
                        + segment.path("departure_time_local").asString().substring(0, 16))
                .collect(Collectors.joining(", "));
    }

    private static JsonNode search(WireMockServer site, String destination, String returnDate) {
        return search(site, "BOG", destination, returnDate);
    }

    private static JsonNode search(WireMockServer site, String origin, String destination, String returnDate) {
        HttpResponse<String> response = send(searchRequest(site, origin, destination, returnDate));
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(OpenApiContract.validate("provider-internal.yaml", "ProviderSearchResult", response.body()))
                .isEmpty();
        return JSON.readTree(response.body());
    }

    private static HttpRequest.Builder searchRequest(
            WireMockServer site, String origin, String destination, String returnDate) {
        String body =
                """
                {"origin":"%s","destination":"%s","departureDate":"2027-01-20",%s\
                "passengers":{"adults":1,"children":0,"infants":0},"cabin":"ECONOMY","preferredCurrency":"USD"}""".formatted(origin, destination, returnDate == null ? "" : "\"returnDate\":\"" + returnDate + "\",");
        return HttpRequest.newBuilder(URI.create(site.baseUrl() + SEARCH_PATH))
                .header("Content-Type", "application/json")
                .POST(BodyPublishers.ofString(body));
    }

    private static HttpResponse<String> live(String id) {
        return send(HttpRequest.newBuilder(
                URI.create(SKYROUTE_AIR.baseUrl() + "/internal/v1/offers/" + id + "?adults=1&children=0&infants=0")));
    }

    private static int state(String state) {
        return send(HttpRequest.newBuilder(URI.create(SKYROUTE_AIR.baseUrl() + SCENARIO))
                        .header("Content-Type", "application/json")
                        .PUT(BodyPublishers.ofString("{\"state\":\"" + state + "\"}")))
                .statusCode();
    }

    private static HttpResponse<String> send(HttpRequest.Builder request) {
        try {
            return HTTP.send(request.timeout(Duration.ofSeconds(15)).build(), BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
