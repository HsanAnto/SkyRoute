package com.skyroute.search.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.search.contract.OpenApiContract;
import com.skyroute.search.support.ServiceTest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

/** {@code GET /api/v1/offers/{offerId}} over HTTP: every status of C1. */
class OfferControllerIntegrationTest extends ServiceTest {

    @Test
    void answersTheStoredOfferInAnotherCurrencyWithoutCallingTheProvider() {
        String offerId = firstOfferId();

        HttpResponse<String> response = get("/api/v1/offers/" + offerId + "?currency=COP&adults=1");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(OpenApiContract.validate("public-search.yaml", "Offer", response.body()))
                .isEmpty();
        JsonNode offer = json(response);
        assertThat(offer.path("offerId").asString()).isEqualTo(offerId);
        assertThat(offer.path("price").toString()).isEqualTo("{\"amount\":\"4000000\",\"currency\":\"COP\"}");
        assertThat(offer.path("approximatePrice").asBoolean()).isTrue();
        assertThat(ADAPTER.getAllServeEvents()).hasSize(1);
    }

    @Test
    void anOfferThatIsNoLongerStoredOrForOtherPassengersAnswers410() {
        String offerId = firstOfferId();

        assertGone(get("/api/v1/offers/" + offerId + "?currency=USD&adults=2"), offerId);

        redis.delete(redis.keys("search:*"));
        assertGone(get("/api/v1/offers/" + offerId + "?currency=USD&adults=1"), offerId);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-an-offer", "stub_ign-001", "..%2e%2e", "a/b"})
    void textThatIsNotAnOfferIdAnswers404(String text) {
        JsonNode problem =
                assertProblem(get("/api/v1/offers/" + text + "?currency=USD&adults=1"), 404, "/problems/not-found");

        assertThat(problem.path("instance").asString()).isEqualTo("/api/v1/offers");
    }

    /** Tomcat refuses an address that is not valid UTF-8 before the service sees it, with its own bare page. */
    @Test
    void anAddressThatIsNotValidTextAnswers400WithoutInternalText() {
        HttpResponse<String> response = get("/api/v1/offers/%F0%9F?currency=USD&adults=1");

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).doesNotContain("Exception", "Apache", "org.", "%F0");
    }

    @Test
    void anIdOverFiveHundredTwelveCharactersAnswers404() {
        assertProblem(get("/api/v1/offers/" + "a".repeat(513) + "?currency=USD&adults=1"), 404, "/problems/not-found");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "currency=USD                                | adults",
                "adults=1                                    | currency",
                "currency=GBP&adults=one&children=-1&infants=x | adults,children,currency,infants",
                "currency=USD&adults=99999999999             | adults",
                "currency=USD&adults=8&children=2            | adults"
            })
    void everyInvalidParameterIsReportedAtOnce(String query, String fields) {
        JsonNode problem = assertProblem(get("/api/v1/offers/anything?" + query), 400, "/problems/validation");

        assertThat(problem.path("errors"))
                .extracting(error -> error.path("field").asString())
                .containsExactlyInAnyOrder(fields.split(","));
    }

    private void assertGone(HttpResponse<String> response, String offerId) {
        JsonNode problem = assertProblem(response, 410, "/problems/offer-unavailable");
        assertThat(problem.toString()).doesNotContain(offerId);
    }

    private String firstOfferId() {
        return json(search(validSearch()))
                .path("offers")
                .path(0)
                .path("offerId")
                .asString();
    }
}
