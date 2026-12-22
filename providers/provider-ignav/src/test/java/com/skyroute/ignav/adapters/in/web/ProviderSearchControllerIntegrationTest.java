package com.skyroute.ignav.adapters.in.web;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.ignav.adapters.out.http.IgnavJson;
import com.skyroute.ignav.support.ServiceTest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

/** C2 {@code POST /internal/v1/offers/search} (BR2.1, BR3.5 to BR3.7, NFR9.9). */
class ProviderSearchControllerIntegrationTest extends ServiceTest {

    @Test
    void answersTheOffersOfTheStandInWithTheirTokensAndNoLink() {
        JsonNode answer = assertAnswer(search(VALID_SEARCH), "ProviderSearchResult");

        assertThat(answer.path("provider").asString()).isEqualTo("IGNAV");
        assertThat(answer.path("realCall").booleanValue()).isFalse();
        JsonNode offer = answer.path("offers").path(0);
        assertThat(offer.path("bookingToken").asString()).isEqualTo("marker-token");
        assertThat(offer.path("bookingType").asString()).isEqualTo("REDIRECT");
        assertThat(offer.has("bookingLink")).isFalse();
        assertThat(offer.path("price").path("amount").asString()).isEqualTo("1000.00");
        JsonNode segment = offer.path("slices").path(0).path("segments").path(0);
        assertThat(segment.path("flightNumber").asString()).isEqualTo("IB6586");
        assertThat(segment.path("departure").asString()).isEqualTo("2027-01-20T15:35");
    }

    @Test
    void noFlightsIsAnAnswerWithoutOffers() {
        searchAnswers(okJson(IgnavJson.fares()));

        assertThat(assertAnswer(search(VALID_SEARCH), "ProviderSearchResult").path("offers"))
                .isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {307, 401, 503})
    void aFailureOfIgnavIs502WithoutRealCall(int status) {
        searchAnswers(aResponse().withStatus(status).withBody(IgnavJson.error("any")));

        assertThat(assertProblem(search(VALID_SEARCH), 502, "/problems/provider-error")
                        .has("realCall"))
                .isFalse();
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "\"origin\":\"BOG\"                  | \"origin\":\"bog\"                  | origin",
                "\"origin\":\"BOG\"                  | \"origin\":null                     | origin",
                "\"destination\":\"MAD\"             | \"destination\":\"MADR\"            | destination",
                "\"destination\":\"MAD\"             | \"destination\":\"BOG\"             | destination",
                "\"departureDate\":\"2027-01-20\"    | \"departureDate\":null              | departureDate",
                "\"cabin\"                           | \"returnDate\":\"2027-01-19\",\"cabin\" | returnDate",
                "{\"adults\":1}                      | null                                | passengers",
                "{\"adults\":1}                      | {}                                  | passengers.adults",
                "{\"adults\":1}                      | {\"adults\":0}                      | passengers.adults",
                "{\"adults\":1}                      | {\"adults\":10}                     | passengers.adults",
                "{\"adults\":1}                      | {\"adults\":1,\"children\":-1}      | passengers.children",
                "{\"adults\":1}                      | {\"adults\":1,\"infants\":2}        | passengers.infants",
                "{\"adults\":1}                      | {\"adults\":5,\"children\":5}       | passengers",
                "\"ECONOMY\"                         | \"economy\"                         | cabin",
                "\"USD\"                             | \"dollars\"                         | preferredCurrency"
            })
    void anInvalidFieldIsNamedAndNothingIsSent(String valid, String invalid, String field) {
        JsonNode problem = assertProblem(search(VALID_SEARCH.replace(valid, invalid)), 400, "/problems/validation");

        assertThat(problem.path("errors").values())
                .extracting(error -> error.path("field").asString())
                .isEqualTo(List.of(field));
        assertThat(IGNAV.getAllServeEvents()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "[]", "{\"departureDate\":\"marker-date\"}", "{\"origin\":"})
    void aBodyThatCannotBeReadIs400AndIsNotRepeated(String body) {
        assertProblem(search(body), 400, "/problems/validation");
        assertThat(IGNAV.getAllServeEvents()).isEmpty();
    }
}
