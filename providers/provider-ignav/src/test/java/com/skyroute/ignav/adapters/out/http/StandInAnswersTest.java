package com.skyroute.ignav.adapters.out.http;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.skyroute.ignav.application.BookingLinkResult;
import com.skyroute.ignav.application.FindBookingLink;
import com.skyroute.ignav.application.IgnavCallsPort;
import com.skyroute.ignav.application.OfferGone;
import com.skyroute.ignav.application.Operation;
import com.skyroute.ignav.application.ProviderFailure;
import com.skyroute.ignav.application.ProviderSearchQuery;
import com.skyroute.ignav.application.ProviderSearchResult;
import com.skyroute.ignav.application.SearchFares;
import com.skyroute.ignav.application.SearchOutcome;
import com.skyroute.ignav.contract.IgnavSpecification;
import com.skyroute.ignav.domain.BookingToken;
import com.skyroute.ignav.domain.IgnavTarget;
import com.skyroute.ignav.domain.OfferSelection;
import com.skyroute.ignav.domain.ProviderOffer;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The answers of the stand-in that Compose runs, loaded from the same files: each has the format of Ignav's published
 * specification, and the adapter does with it what the file is for (NFR12.4).
 */
class StandInAnswersTest {

    private static final Path FILES = Path.of("..", "..", "infra", "docker-compose", "wiremock", "ignav");
    private static final LocalDate DEPARTURE = LocalDate.of(2027, 1, 20);
    private static final LocalDate RETURN = LocalDate.of(2027, 2, 1);

    private static final WireMockServer STAND_IN =
            new WireMockServer(options().dynamicPort().usingFilesUnderDirectory(FILES.toString()));
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final ExecutorService EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    private static SearchFares searchFares;

    @BeforeAll
    static void start() {
        STAND_IN.start();
        searchFares = new SearchFares(client(false), new NoMeasurements());
    }

    @AfterAll
    static void stop() {
        STAND_IN.stop();
        HTTP.close();
        EXECUTOR.shutdownNow();
    }

    /** Measures nothing: only the answers matter here. */
    private static final class NoMeasurements implements IgnavCallsPort {
        @Override
        public <T> T measure(Operation operation, Supplier<Measured<T>> call) {
            return call.get().answer();
        }
    }

    // ---- the format of Ignav

    @ParameterizedTest
    @CsvSource({
        "one-way,    BOG, MAD, 200, FareSearchResponseModel",
        "round-trip, BOG, MAD, 200, FareSearchResponseModel",
        "one-way,    BOG, SCL, 200, FareSearchResponseModel",
        "round-trip, BOG, SCL, 200, FareSearchResponseModel",
        "one-way,    BOG, EZE, 200, FareSearchResponseModel",
        "one-way,    BOG, LIM, 200, FareSearchResponseModel",
        "one-way,    BOG, GRU, 200, FareSearchResponseModel",
        "one-way,    BOG, LPB, 404, ErrorResponseModel",
        "one-way,    EZE, LIS, 200, FareSearchResponseModel",
        "round-trip, EZE, LIS, 200, FareSearchResponseModel"
    })
    void everyFareAnswerHasTheFormatOfIgnav(String path, String origin, String destination, int status, String schema)
            throws Exception {
        HttpResponse<String> answer =
                post("/api/fares/" + path, "{\"origin\":\"" + origin + "\",\"destination\":\"" + destination + "\"}");

        assertThat(answer.statusCode()).isEqualTo(status);
        assertThat(IgnavSpecification.validate(schema, answer.body())).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
        "stand-in-one-way-1,    200, BookingOptionsResponseModel",
        "stand-in-one-way-2,    200, BookingOptionsResponseModel",
        "stand-in-round-trip-1, 200, BookingOptionsResponseModel",
        "stand-in-round-trip-2, 200, BookingOptionsResponseModel",
        "anything-else,         404, ErrorResponseModel"
    })
    void everyLinkAnswerHasTheFormatOfIgnav(String token, int status, String schema) throws Exception {
        HttpResponse<String> answer = post("/api/fares/booking-links", "{\"ignav_id\":\"" + token + "\"}");

        assertThat(answer.statusCode()).isEqualTo(status);
        assertThat(IgnavSpecification.validate(schema, answer.body())).isEmpty();
    }

    /** Fails when a stub is added without a row above. */
    @Test
    void everyStubIsAskedAbove() {
        assertThat(STAND_IN.getStubMappings()).hasSize(14);
    }

    // ---- what the adapter makes of them

    @Test
    void aSearchGivesTwoOffersAndTheirLinks() {
        List<ProviderOffer> offers = offers("MAD", null);

        assertThat(offers)
                .extracting(offer -> offer.price().amount().toPlainString())
                .containsExactly("1000.00", "1150.50");
        assertThat(offers).allSatisfy(offer -> assertThat(offer.slices()).hasSize(1));
        assertThat(link(offers.get(0), 1))
                .contains("https://www.example.com/iberia/book?flight=IB6586&date=2027-01-20");
        assertThat(link(offers.get(1), 1)).isEmpty();
    }

    @Test
    void aRoundTripHasItsReturnAndALinkForBothDirections() {
        List<ProviderOffer> offers = offers("MAD", RETURN);

        assertThat(offers)
                .hasSize(2)
                .allSatisfy(offer -> assertThat(offer.slices()).hasSize(2));
        assertThat(link(offers.get(0), 2))
                .hasValueSatisfying(link -> assertThat(link).contains("IB6586,IB6585"));
        assertThat(link(offers.get(1), 2)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"EZE", "LPB"})
    void aRouteWithoutFlightsGivesNoOffers(String destination) {
        assertThat(offers(destination, null)).isEmpty();
    }

    @Test
    void itinerariesThatCannotBeUsedAreAFailureAndNotAnEmptyResult() {
        assertThat(search("BOG", "LIM", null)).isEqualTo(new ProviderFailure(false));
    }

    @Test
    void ofALargeAnswerTheTwoHundredCheapestAreOffered() {
        List<ProviderOffer> offers = offers("GRU", null);

        assertThat(offers).hasSize(OfferSelection.MAX_OFFERS);
        assertThat(offers).extracting(ProviderOffer::providerOfferId).doesNotHaveDuplicates();
        assertThat(offers)
                .extracting(offer -> offer.price().amount().toPlainString())
                .contains("770.50", "969.50");
        assertThat(offers)
                .allSatisfy(offer -> assertThat(offer.bookingToken().value()).hasSizeGreaterThan(2_000));
    }

    /** The load test compares its times with these: 3.6 s one way and 7.6 s round trip. */
    @ParameterizedTest
    @CsvSource({", 1, 3600", "2027-02-01, 2, 7600"})
    void departuresFromBuenosAiresGiveFiftyOffersAfterTheTimeOfTheRealIgnav(
            LocalDate returnDate, int directions, long millis) {
        long start = System.nanoTime();
        List<ProviderOffer> offers = offers("EZE", "LIS", returnDate);

        assertThat(Duration.ofNanos(System.nanoTime() - start))
                .isBetween(Duration.ofMillis(millis), Duration.ofMillis(millis + 1_000));
        assertThat(offers)
                .hasSize(50)
                .allSatisfy(offer -> assertThat(offer.slices()).hasSize(directions));
        assertThat(offers).extracting(ProviderOffer::providerOfferId).doesNotHaveDuplicates();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void theSecondOfferHasNoSuitableLinkWithOrWithoutAgencies(boolean includeAgencies) {
        FindBookingLink links = new FindBookingLink(client(includeAgencies), new NoMeasurements(), includeAgencies);

        assertThat(links.find(new BookingToken("stand-in-one-way-2"), 1)).isEqualTo(new BookingLinkResult(false, null));
    }

    @Test
    void aTokenOfAnotherModeIsGone() {
        FindBookingLink links = new FindBookingLink(client(false), new NoMeasurements(), false);

        assertThat(links.find(new BookingToken("a-token-of-the-real-ignav"), 1)).isEqualTo(new OfferGone(false));
    }

    // ---- helpers

    private static List<ProviderOffer> offers(String destination, LocalDate returnDate) {
        return offers("BOG", destination, returnDate);
    }

    private static List<ProviderOffer> offers(String origin, String destination, LocalDate returnDate) {
        SearchOutcome outcome = search(origin, destination, returnDate);
        assertThat(outcome).isInstanceOf(ProviderSearchResult.class);
        ProviderSearchResult result = (ProviderSearchResult) outcome;
        assertThat(result.realCall()).isFalse();
        return result.offers();
    }

    private static SearchOutcome search(String origin, String destination, LocalDate returnDate) {
        return searchFares.search(
                new ProviderSearchQuery(origin, destination, DEPARTURE, returnDate, 1, 0, 0, "ECONOMY", "USD"));
    }

    private static Optional<String> link(ProviderOffer offer, int slices) {
        FindBookingLink links = new FindBookingLink(client(false), new NoMeasurements(), false);
        BookingLinkResult result = (BookingLinkResult) links.find(offer.bookingToken(), slices);
        return Optional.ofNullable(result.link()).map(link -> link.value());
    }

    private static IgnavClient client(boolean includeAgencies) {
        Duration limit = Duration.ofSeconds(12);
        return new IgnavClient(
                new IgnavTarget(URI.create(STAND_IN.baseUrl()), null, false),
                includeAgencies,
                limit,
                limit,
                Duration.ofSeconds(1),
                EXECUTOR);
    }

    private static HttpResponse<String> post(String path, String body) throws IOException, InterruptedException {
        return HTTP.send(
                HttpRequest.newBuilder(URI.create(STAND_IN.baseUrl() + path))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build(),
                BodyHandlers.ofString());
    }
}
