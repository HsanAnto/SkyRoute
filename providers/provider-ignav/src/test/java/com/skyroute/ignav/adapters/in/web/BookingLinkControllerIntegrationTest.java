package com.skyroute.ignav.adapters.in.web;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.ignav.adapters.out.http.IgnavJson;
import com.skyroute.ignav.support.ServiceTest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;

/** C2 {@code POST /internal/v1/offers/booking-link} (BR4.3 to BR4.5, NFR9.7, NFR9.9). */
class BookingLinkControllerIntegrationTest extends ServiceTest {

    @Test
    void answersTheLinkAndNeverOpensIt() {
        JsonNode answer = assertAnswer(link(VALID_LINK), "BookingLinkResult");

        assertThat(answer.path("provider").asString()).isEqualTo("IGNAV");
        assertThat(answer.path("realCall").booleanValue()).isFalse();
        assertThat(answer.path("available").booleanValue()).isTrue();
        assertThat(answer.path("bookingLink").asString()).isEqualTo("https://www.example.com/marker-link");
        assertThat(IGNAV.getAllServeEvents())
                .singleElement()
                .satisfies(event -> assertThat(event.getRequest().getUrl()).isEqualTo("/api/fares/booking-links"));
    }

    @Test
    void noSuitableLinkIsAnAnswerWithoutOne() {
        linkAnswers(okJson(IgnavJson.links()));

        JsonNode answer = assertAnswer(link(VALID_LINK), "BookingLinkResult");

        assertThat(answer.path("available").booleanValue()).isFalse();
        assertThat(answer.has("bookingLink")).isFalse();
    }

    @Test
    void aRoundTripNeedsOneLinkForBothDirections() {
        JsonNode answer = assertAnswer(link(VALID_LINK.replace(":1", ":2")), "BookingLinkResult");

        assertThat(answer.path("available").booleanValue()).isFalse();
    }

    @Test
    void aTokenIgnavNoLongerKnowsIs410() {
        linkAnswers(aResponse().withStatus(404).withBody(IgnavJson.error("ignav_id_not_found")));

        assertProblem(link(VALID_LINK), 410, "/problems/offer-unavailable");
    }

    @Test
    void aFailureOfIgnavIs502WithoutRealCall() {
        linkAnswers(aResponse().withStatus(500));

        assertThat(assertProblem(link(VALID_LINK), 502, "/problems/provider-error")
                        .has("realCall"))
                .isFalse();
    }

    @ParameterizedTest
    @MethodSource("invalid")
    void everyInvalidFieldIsNamedWithoutItsValue(String body, List<String> fields) {
        JsonNode problem = assertProblem(link(body), 400, "/problems/validation");

        assertThat(problem.path("errors").values())
                .extracting(error -> error.path("field").asString())
                .isEqualTo(fields);
        assertThat(IGNAV.getAllServeEvents()).isEmpty();
    }

    static List<Object[]> invalid() {
        return List.of(
                new Object[] {"{}", List.of("bookingToken", "slices")},
                new Object[] {VALID_LINK.replace("marker-token", ""), List.of("bookingToken")},
                new Object[] {VALID_LINK.replace("marker-token", "marker-tokén"), List.of("bookingToken")},
                new Object[] {VALID_LINK.replace("marker-token", "t".repeat(2049)), List.of("bookingToken")},
                new Object[] {VALID_LINK.replace(":1", ":0"), List.of("slices")},
                new Object[] {VALID_LINK.replace(":1", ":3"), List.of("slices")});
    }
}
