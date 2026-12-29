package com.skyroute.search.adapters.in.web;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.skyroute.search.support.SiteAnswers.AIR_ID;
import static com.skyroute.search.support.SiteAnswers.ok;
import static com.skyroute.search.support.SpanRecorder.tag;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.http.HttpHeader;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.skyroute.search.contract.OpenApiContract;
import com.skyroute.search.support.SpanRecorder;
import com.skyroute.search.support.ThreeSitesTest;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalManagementPort;
import tools.jackson.databind.JsonNode;

/** C1 with three sites, over HTTP: the statuses, the cards, the tags and the live details. */
@ExtendWith(OutputCaptureExtension.class)
class ThreeSitesIntegrationTest extends ThreeSitesTest {

    @LocalManagementPort
    private int managementPort;

    @Autowired
    private SpanRecorder recorder;

    @Autowired
    private SdkTracerProvider tracing;

    // ---- the search

    @Test
    void theSameFlightIsOneCardWithBothSitesAndTheTagsNameOffersOfTheAnswer() {
        JsonNode result = found(search(validSearch()));

        assertThat(result.path("status").asString()).isEqualTo("COMPLETE");
        assertThat(entries(result))
                .containsExactly("IGNAV OK 2 false", "SERPAPI OK 2 false", "SKYROUTE_AIR OK 1 false");
        assertThat(cards(result))
                .containsExactlyInAnyOrder(
                        "SERPAPI 980.00", "IGNAV 1150.50", "SKYROUTE_AIR 1200.00", "SERPAPI 1400.00");
        JsonNode shared = card(result, "980.00");
        assertThat(shared.path("alsoAvailableAt")).hasSize(1);
        JsonNode other = shared.path("alsoAvailableAt").path(0);
        assertThat(other.path("provider").asString()).isEqualTo("IGNAV");
        assertThat(other.path("price").path("amount").asString()).isEqualTo("1000.00");
        assertThat(other.path("bookingLinkOnRequest").asBoolean()).isTrue();
        assertThat(other.has("bookingLink")).isFalse();
        assertThat(card(result, "1200.00").has("alsoAvailableAt")).isFalse();

        assertThat(result.path("tags").path("best").asString())
                .isEqualTo(result.path("offers").path(0).path("offerId").asString());
        assertThat(result.path("tags").path("cheapest").asString()).isEqualTo(id(shared));
        assertThat(result.path("tags").path("fastest").asString()).isEqualTo(id(card(result, "1200.00")));
    }

    @Test
    void theNextSearchTakesTwoSitesFromTheStoreAndAsksSkyRouteAirAgain() {
        search(validSearch());

        JsonNode again = found(search(validSearch()));

        assertThat(entries(again)).containsExactly("IGNAV OK 2 true", "SERPAPI OK 2 true", "SKYROUTE_AIR OK 1 false");
        assertThat(calls(ADAPTER)).isEqualTo(1);
        assertThat(calls(SERPAPI)).isEqualTo(1);
        assertThat(calls(SKYROUTE_AIR)).isEqualTo(2);
        assertThat(redis.keys("search:v2:*")).hasSize(2).noneMatch(key -> key.contains("SKYROUTE_AIR"));
        assertThat(redis.hasKey("quota:SKYROUTE_AIR")).isFalse();
    }

    @Test
    void sitesThatFailLeaveAPartialAnswerWithTheOffersOfTheOthers() {
        fails(ADAPTER, 500);
        breaksOff(SERPAPI);

        JsonNode result = found(search(validSearch()));

        assertThat(result.path("status").asString()).isEqualTo("PARTIAL");
        assertThat(entries(result))
                .containsExactly("IGNAV ERROR 0 false", "SERPAPI ERROR 0 false", "SKYROUTE_AIR OK 1 false");
        assertThat(cards(result)).containsExactly("SKYROUTE_AIR 1200.00");
        assertThat(calls(ADAPTER)).as("the call and its retry").isEqualTo(2);
    }

    @ParameterizedTest
    @MethodSource("everyFaultOfEverySite")
    void anyFaultOfOneSiteLeavesTheOffersOfTheOtherTwo(String broken, String fault, String status) {
        WireMockServer site = sites().get(broken);
        site.resetAll();
        site.stubFor(any(anyUrl()).willReturn(faulty(broken, fault)));

        JsonNode result = found(search(validSearch()));

        assertThat(result.path("status").asString()).isEqualTo("PARTIAL");
        assertThat(entries(result)).contains(broken + " " + status + " 0 false");
        assertThat(entries(result))
                .filteredOn(entry -> !entry.startsWith(broken))
                .hasSize(2)
                .allSatisfy(entry -> assertThat(entry).contains(" OK "));
        List<String> others =
                sites().keySet().stream().filter(name -> !name.equals(broken)).toList();
        assertThat(sellers(result)).containsExactlyInAnyOrderElementsOf(others);
    }

    static Stream<Arguments> everyFaultOfEverySite() {
        return sites().keySet().stream()
                .flatMap(site -> Stream.of(
                        Arguments.of(site, "a 500", "ERROR"),
                        Arguments.of(site, "a lost connection", "ERROR"),
                        Arguments.of(site, "an answer that cannot be read", "ERROR"),
                        Arguments.of(site, "an answer over 2 MB", "ERROR"),
                        Arguments.of(site, "no answer in time", "TIMEOUT")));
    }

    @Test
    void noFlightsAtAnySiteIsACompleteAnswerWithoutTags() {
        adapterAnswers(ok("{\"provider\":\"IGNAV\",\"realCall\":false,\"offers\":[]}"));
        answers(SERPAPI, ok("{\"provider\":\"SERPAPI\",\"realCall\":false,\"offers\":[]}"));
        answers(SKYROUTE_AIR, ok("{\"provider\":\"SKYROUTE_AIR\",\"realCall\":false,\"offers\":[]}"));

        JsonNode result = found(search(validSearch()));

        assertThat(result.path("status").asString()).isEqualTo("COMPLETE");
        assertThat(result.path("offers")).isEmpty();
        assertThat(result.has("tags")).isFalse();
    }

    @Test
    void withNoSiteAtAllTheAnswerIs503AndTheServiceStaysHealthy(CapturedOutput output) {
        fails(ADAPTER, 500);
        fails(SERPAPI, 404);
        breaksOff(SKYROUTE_AIR);

        HttpResponse<String> response = search(validSearch());

        assertProblem(response, 503, "/problems/no-provider-available");
        assertHidesTheReason(response.body());
        assertThat(output.getAll()).doesNotContain("marker-internal-text");
        assertThat(send(HttpRequest.newBuilder(URI.create("http://localhost:" + managementPort + "/actuator/health")))
                        .body())
                .contains("\"status\":\"UP\"");
    }

    @Test
    void everyCallOfASearchCarriesItsCorrelationId() {
        fails(ADAPTER, 500);

        search(validSearch());

        List<ServeEvent> events = new ArrayList<>();
        List.of(ADAPTER, SERPAPI, SKYROUTE_AIR).forEach(site -> events.addAll(site.getAllServeEvents()));
        assertThat(events)
                .hasSize(4)
                .extracting(event -> event.getRequest().header("X-Correlation-Id"))
                .extracting(HttpHeader::firstValue)
                .containsOnly(CORRELATION_ID);
    }

    @Test
    void oneTraceShowsTheThreeSitesTheirCallsAndTheRetryWithOneCorrelationId() {
        fails(ADAPTER, 500);

        search(validSearch());

        List<SpanData> spans = recorder.spans(tracing);
        assertThat(spans).allSatisfy(span -> {
            assertThat(tag(span, "correlation.id")).as(span.getName()).isEqualTo(CORRELATION_ID);
            assertThat(span.getTraceId()).isEqualTo(spans.getFirst().getTraceId());
        });
        assertThat(spans)
                .filteredOn(span -> span.getName().equals("provider.search"))
                .extracting(span -> tag(span, "provider") + " " + tag(span, "status"))
                .containsExactlyInAnyOrder("IGNAV ERROR", "SERPAPI OK", "SKYROUTE_AIR OK");
        assertThat(spans)
                .filteredOn(span -> span.getName().equals("provider.call"))
                .extracting(span -> tag(span, "provider") + " " + tag(span, "attempt") + " " + tag(span, "status"))
                .containsExactlyInAnyOrder("IGNAV 1 ERROR", "IGNAV 2 ERROR", "SERPAPI 1 OK", "SKYROUTE_AIR 1 OK");
        assertThat(spans)
                .filteredOn(span -> span.getName().equals("provider.search"))
                .extracting(SpanData::getParentSpanId)
                .as("side by side under the request")
                .hasSize(3)
                .containsOnly(spans.stream()
                        .filter(span -> span.getKind() == SpanKind.SERVER)
                        .findFirst()
                        .orElseThrow()
                        .getSpanId());
    }

    // ---- the header for the gateway (BR7.2)

    @Test
    void aSearchTellsTheGatewayItsKindAndWhetherItCameFromTheStore() {
        String roundTrip = validSearch()
                .replace(
                        "\"passengers\"",
                        "\"returnDate\":\"%s\",\"passengers\""
                                .formatted(departure().plusDays(7)));

        assertThat(summary(search(validSearch()))).containsExactly("ONE_WAY;LIVE");
        assertThat(summary(search(validSearch()))).containsExactly("ONE_WAY;STORED");
        assertThat(summary(search(roundTrip))).containsExactly("ROUND_TRIP;LIVE");
        assertThat(summary(search(roundTrip))).containsExactly("ROUND_TRIP;STORED");
    }

    @Test
    void aSearchWithoutAnyAnswerTellsItsKindToo() {
        fails(ADAPTER, 500);
        fails(SERPAPI, 500);
        fails(SKYROUTE_AIR, 500);

        HttpResponse<String> response = search(validSearch());

        assertProblem(response, 503, "/problems/no-provider-available");
        assertThat(summary(response)).containsExactly("ONE_WAY;LIVE");
    }

    @Test
    void everythingThatIsNoValidSearchHasNoSuchHeader() {
        fails(SKYROUTE_AIR, 500);

        HttpResponse<String> liveCheck = details(airId(AIR_ID));

        assertThat(liveCheck.statusCode()).isEqualTo(503);
        assertThat(List.of(
                        search("{}"),
                        search("[]"),
                        liveCheck,
                        get("/api/v1/airports?query=bog"),
                        get("/api/v1/unknown")))
                .allSatisfy(response -> assertThat(summary(response)).isEmpty());
    }

    private static List<String> summary(HttpResponse<String> response) {
        return response.headers().allValues("X-Search-Summary");
    }

    /** BR4.3: the offer of the other site keeps its own ID, so its details and its link are its own. */
    @Test
    void theOfferOfTheOtherSiteOpensByItsOwnId() {
        adapterAnswersLinks(linkFound());
        String other = id(card(found(search(validSearch())), "980.00")
                .path("alsoAvailableAt")
                .path(0));

        JsonNode details = json(details(other));
        assertThat(details.path("provider").asString()).isEqualTo("IGNAV");
        assertThat(details.path("price").path("amount").asString()).isEqualTo("1000.00");
        assertThat(details.has("alsoAvailableAt")).isFalse();
        assertThat(json(press(other)).path("bookingLink").asString()).isEqualTo(LINK);
        assertThat(redis.opsForHash().get("quota:IGNAV", "lifetime")).isEqualTo("0");
    }

    // ---- live details of SkyRoute Air (BR8.1, BR8.2)

    @Test
    void theDetailsOfASkyRouteAirOfferAreAskedLive() {
        String offerId = id(card(found(search(validSearch())), "1200.00"));

        HttpResponse<String> response = details(offerId);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(OpenApiContract.validate("public-search.yaml", "Offer", response.body()))
                .isEmpty();
        assertThat(json(response).path("price").path("amount").asString())
                .as("the price of now")
                .isEqualTo("1250.00");
        SKYROUTE_AIR.verify(
                1,
                getRequestedFor(urlEqualTo("/internal/v1/offers/" + AIR_ID + "?adults=1&children=0&infants=0"))
                        .withHeader("X-Correlation-Id", equalTo(CORRELATION_ID)));
    }

    @Test
    void anOfferThatIsNoLongerSoldAnswers410() {
        fails(SKYROUTE_AIR, 410);

        assertProblem(details(airId(AIR_ID)), 410, "/problems/offer-unavailable");
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 500, 502})
    void aLiveCheckThatFailsAnswers503AfterOneCall(int status) {
        fails(SKYROUTE_AIR, status);

        HttpResponse<String> response = details(airId(AIR_ID));

        assertProblem(response, 503, "/problems/no-provider-available");
        assertHidesTheReason(response.body());
        assertThat(calls(SKYROUTE_AIR)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"../holds", "a/b", "a?b=c", "a b", "a%2Fb"})
    void anIdWithAnotherFormAnswers404WithoutACall(String text) {
        assertProblem(details(airId(text)), 404, "/problems/not-found");

        SKYROUTE_AIR.verify(0, anyRequestedFor(anyUrl()));
    }

    @Test
    void noIdOfAnOfferAndNoInternalAddressReachesALogLineASpanOrAnError(CapturedOutput output) {
        details(airId(AIR_ID));
        fails(SKYROUTE_AIR, 502);
        HttpResponse<String> failed = details(airId(AIR_ID));
        breaksOff(SKYROUTE_AIR);
        HttpResponse<String> lost = details(airId(AIR_ID));

        String spans = recorder.spans(tracing).toString();
        assertThat(recorder.spans(tracing))
                .filteredOn(span -> span.getName().equals("http get"))
                .hasSize(3)
                .extracting(span -> tag(span, "http.url"))
                .allSatisfy(url -> assertThat(url).contains("/internal/v1/offers/{providerOfferId}?"));
        for (String text : List.of(spans, output.getAll(), failed.body(), lost.body())) {
            assertThat(text).doesNotContain(AIR_ID, airId(AIR_ID), "marker-internal-text");
        }
    }

    // ---- helpers

    @BeforeEach
    void forgetSpans() {
        recorder.clear(tracing);
    }

    private static JsonNode found(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(OpenApiContract.validate("public-search.yaml", "SearchResult", response.body()))
                .isEmpty();
        return json(response);
    }

    private HttpResponse<String> details(String offerId) {
        return get("/api/v1/offers/" + offerId + "?currency=USD&adults=1");
    }

    private static String airId(String providerOfferId) {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(("SKYROUTE_AIR." + "." + providerOfferId).getBytes(StandardCharsets.US_ASCII));
    }

    private static List<String> entries(JsonNode result) {
        return result.path("providers")
                .valueStream()
                .map(entry -> entry.path("provider").asString() + " "
                        + entry.path("status").asString() + " "
                        + entry.path("offers").asInt() + " "
                        + entry.path("fromCache").asBoolean())
                .toList();
    }

    private static List<String> cards(JsonNode result) {
        return result.path("offers")
                .valueStream()
                .map(offer -> offer.path("provider").asString() + " "
                        + offer.path("price").path("amount").asString())
                .toList();
    }

    /** Every site that sells an offer of the answer, on a card or as another site of one. */
    private static Set<String> sellers(JsonNode result) {
        return result.path("offers")
                .valueStream()
                .flatMap(offer -> Stream.concat(
                        Stream.of(offer.path("provider").asString()),
                        offer.path("alsoAvailableAt")
                                .valueStream()
                                .map(other -> other.path("provider").asString())))
                .collect(Collectors.toSet());
    }

    private static Map<String, WireMockServer> sites() {
        return Map.of("IGNAV", ADAPTER, "SERPAPI", SERPAPI, "SKYROUTE_AIR", SKYROUTE_AIR);
    }

    private static ResponseDefinitionBuilder faulty(String site, String fault) {
        return switch (fault) {
            case "a 500" -> aResponse().withStatus(500);
            case "a lost connection" -> aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER);
            case "an answer that cannot be read" -> ok("{\"provider\":\"" + site + "\",\"offers\":[{");
            case "an answer over 2 MB" ->
                ok("{\"provider\":\"" + site + "\",\"realCall\":false,\"offers\":[" + " ".repeat(2 * 1024 * 1024)
                        + "]}");
            case "no answer in time" -> ok("{}").withFixedDelay(14_000);
            default -> throw new IllegalArgumentException(fault);
        };
    }

    private static JsonNode card(JsonNode result, String amount) {
        return result.path("offers")
                .valueStream()
                .filter(offer -> offer.path("price").path("amount").asString().equals(amount))
                .findFirst()
                .orElseThrow();
    }

    private static String id(JsonNode offer) {
        return offer.path("offerId").asString();
    }

    private static int calls(WireMockServer site) {
        return site.getAllServeEvents().size();
    }

    /** Takes every request and closes the connection. */
    private static void breaksOff(WireMockServer site) {
        site.resetAll();
        site.stubFor(any(anyUrl()).willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));
    }

    private static void assertHidesTheReason(String body) {
        assertThat(body).doesNotContain("marker-internal-text", "IGNAV", "SERPAPI", "SKYROUTE_AIR", "ERROR", "TIMEOUT");
    }
}
