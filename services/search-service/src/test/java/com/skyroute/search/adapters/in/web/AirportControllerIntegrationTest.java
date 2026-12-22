package com.skyroute.search.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.search.contract.OpenApiContract;
import com.skyroute.search.support.ServiceTest;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

/** {@code GET /api/v1/airports} over HTTP, and the answers for addresses that do not exist. */
class AirportControllerIntegrationTest extends ServiceTest {

    @Test
    void suggestsAirportsInTheC1Shape() {
        HttpResponse<String> response = get("/api/v1/airports?query=bog");

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode airports = json(response);
        assertThat(airports).hasSizeBetween(1, 10);
        assertThat(airports.path(0).path("iataCode").asString()).isEqualTo("BOG");
        for (JsonNode airport : airports) {
            assertThat(OpenApiContract.validate("public-search.yaml", "Airport", airport.toString()))
                    .isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "b", "%20%20b%20", "zzzzzz"})
    void aShortQueryOrNoMatchAnswersAnEmptyList(String query) {
        HttpResponse<String> response = get("/api/v1/airports?query=" + query);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("[]");
    }

    @Test
    void aMissingOrTooLongQueryAnswers400() {
        for (String path : new String[] {"/api/v1/airports", "/api/v1/airports?query=" + "a".repeat(61)}) {
            JsonNode problem = assertProblem(get(path), 400, "/problems/validation");

            assertThat(problem.path("errors")).hasSize(1);
            assertThat(problem.path("errors").path(0).path("field").asString()).isEqualTo("query");
        }
    }

    @Test
    void anUnknownAddressOrMethodGivesAProblemWithoutInternalText() {
        assertProblem(get("/api/v1/unknown"), 404, "/problems/not-found");
        HttpResponse<String> wrongMethod = send(request("/api/v1/airports").DELETE());
        assertProblem(wrongMethod, 405, "about:blank");
        assertThat(wrongMethod.headers().firstValue("Allow")).isPresent();
        assertProblem(
                send(request("/api/v1/airports?query=bog")
                        .header("Accept", "application/xml")
                        .method("GET", HttpRequest.BodyPublishers.noBody())),
                406,
                "about:blank");
    }
}
