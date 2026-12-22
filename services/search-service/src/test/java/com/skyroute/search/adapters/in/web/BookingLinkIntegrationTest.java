package com.skyroute.search.adapters.in.web;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.search.contract.OpenApiContract;
import com.skyroute.search.support.ServiceTest;
import com.skyroute.search.support.SpanRecorder;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.JsonNode;

/** {@code POST /api/v1/offers/{offerId}/booking-link} over HTTP: every status of C1. */
@ExtendWith(OutputCaptureExtension.class)
class BookingLinkIntegrationTest extends ServiceTest {

    private static final String TOKEN = "marker-token-001";

    @Autowired
    private SpanRecorder recorder;

    @Autowired
    private SdkTracerProvider tracing;

    @Test
    void aSearchOffersALinkOnRequestAndAPressGivesIt() {
        adapterAnswersLinks(linkFound());
        HttpResponse<String> search = search(validSearch());
        JsonNode offer = json(search).path("offers").path(0);
        assertThat(OpenApiContract.validate("public-search.yaml", "SearchResult", search.body()))
                .isEmpty();
        assertThat(offer.path("bookingLinkOnRequest").asBoolean()).isTrue();
        assertThat(offer.has("bookingLink")).isFalse();
        assertThat(search.body()).as("the token stays inside").doesNotContain("bookingToken", TOKEN);
        String offerId = offer.path("offerId").asString();

        HttpResponse<String> response = press(offerId);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(OpenApiContract.validate("public-search.yaml", "BookingLink", response.body()))
                .isEmpty();
        assertThat(response.body()).isEqualTo("{\"available\":true,\"bookingLink\":\"" + LINK + "\"}");
        ADAPTER.verify(
                1,
                postRequestedFor(urlEqualTo(ADAPTER_LINK_PATH))
                        .withRequestBody(equalToJson("{\"bookingToken\":\"" + TOKEN + "\",\"slices\":1}")));

        assertThat(press(offerId).body()).isEqualTo(response.body());
        assertThat(linkCalls()).as("the second press needs no call").isEqualTo(1);
        JsonNode details = json(get("/api/v1/offers/" + offerId + "?currency=USD&adults=1"));
        assertThat(details.path("bookingLinkOnRequest").asBoolean()).isTrue();
    }

    @Test
    void anOfferWithoutASuitableLinkSaysSoAndIsNotAskedAgain() {
        adapterAnswersLinks(
                linkAnswer(200, "{\"provider\":\"IGNAV\",\"available\":false,\"latencyMs\":5,\"realCall\":false}"));
        String offerId = offerId(1);

        for (int i = 0; i < 2; i++) {
            HttpResponse<String> response = press(offerId);
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).isEqualTo("{\"available\":false}");
            assertThat(OpenApiContract.validate("public-search.yaml", "BookingLink", response.body()))
                    .isEmpty();
        }
        assertThat(linkCalls()).isEqualTo(1);
    }

    @Test
    void anOfferTheProviderForgotAnswers410AndTheNextSearchCallsAgain() {
        adapterAnswersLinks(linkAnswer(410, "{\"type\":\"/problems/offer-unavailable\"}"));
        String offerId = offerId(0);

        assertHidesTheId(assertProblem(press(offerId), 410, "/problems/offer-unavailable"), offerId);

        assertThat(json(search(validSearch()))
                        .path("providers")
                        .path(0)
                        .path("fromCache")
                        .asBoolean())
                .isFalse();
    }

    @Test
    void anOfferThatIsNoLongerStoredAnswers410() {
        String offerId = offerId(0);
        redis.delete(redis.keys("search:*"));

        assertHidesTheId(assertProblem(press(offerId), 410, "/problems/offer-unavailable"), offerId);
        assertThat(linkCalls()).isZero();
    }

    @Test
    void aProviderAtItsLimitAnswersProviderPaused() {
        String offerId = offerId(0);
        redis.opsForHash().put("quota:IGNAV", "lifetime", "900");

        assertHidesTheId(assertProblem(press(offerId), 503, "/problems/provider-paused"), offerId);
        assertThat(linkCalls()).isZero();
    }

    @Test
    void aFailedLookupAnswersNoProviderAvailableWithoutTheTextOfTheAdapter() {
        adapterAnswersLinks(linkAnswer(502, "{\"type\":\"/problems/provider-error\",\"detail\":\"adapter text\"}"));
        String offerId = offerId(0);

        JsonNode problem = assertProblem(press(offerId), 503, "/problems/no-provider-available");

        assertHidesTheId(problem, offerId);
        assertThat(problem.toString()).doesNotContain("adapter text", "search");
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-an-offer", "stub_ign-001", "..%2e%2e", "a/b"})
    void textThatIsNotAnOfferIdAnswers404(String text) {
        JsonNode problem = assertProblem(press(text), 404, "/problems/not-found");

        assertThat(problem.path("instance").asString()).isEqualTo("/api/v1/offers");
    }

    @Test
    void readingTheAddressNeverSpendsACall() {
        String offerId = offerId(0);

        HttpResponse<String> response = get("/api/v1/offers/" + offerId + "/booking-link");

        assertThat(response.statusCode()).isEqualTo(405);
        assertThat(response.body()).doesNotContain(offerId);
        assertThat(linkCalls()).isZero();
    }

    @Test
    void aBodyThatNobodyAskedForIsIgnoredUnlessItIsTooLarge() {
        adapterAnswersLinks(linkFound());
        String offerId = offerId(0);

        assertThat(pressWith(offerId, "this is not JSON").statusCode()).isEqualTo(200);
        assertProblem(pressWith(offerId, "x".repeat(16 * 1024 + 1)), 413, "/problems/payload-too-large");
    }

    @Test
    void noOfferIdTokenOrLinkReachesALogLineOrASpan(CapturedOutput output) {
        adapterAnswersLinks(linkFound());
        String offerId = offerId(0);
        recorder.clear(tracing);

        press(offerId);
        press(offerId);
        redis.delete(redis.keys("search:link:*"));
        adapterAnswersLinks(aResponse().withStatus(200).withBody("{\"bookingLink\":\"" + LINK + "\""));
        press(offerId);
        adapterAnswersLinks(linkAnswer(410, "{}"));
        redis.delete(redis.keys("search:claim:*"));
        press(offerId);

        String spans = recorder.spans(tracing).toString();
        assertThat(spans)
                .contains("booking.link", "/api/v1/offers/{offerId}")
                .doesNotContain(offerId, "ign_001", TOKEN, "marker-link", "search:link", "search:claim");
        assertThat(output.getAll()).doesNotContain(offerId, "ign_001", TOKEN, "marker-link");
    }

    private static void assertHidesTheId(JsonNode problem, String offerId) {
        assertThat(problem.toString()).doesNotContain(offerId, "ign_001", TOKEN);
    }

    private HttpResponse<String> pressWith(String offerId, String body) {
        return send(request("/api/v1/offers/" + offerId + "/booking-link")
                .header("Content-Type", "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    private static int linkCalls() {
        return ADAPTER.findAll(postRequestedFor(urlEqualTo(ADAPTER_LINK_PATH))).size();
    }
}
