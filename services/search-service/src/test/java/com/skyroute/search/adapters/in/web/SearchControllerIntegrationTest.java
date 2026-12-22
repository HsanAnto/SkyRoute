package com.skyroute.search.adapters.in.web;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.search.contract.OpenApiContract;
import com.skyroute.search.support.ServiceTest;
import java.io.ByteArrayInputStream;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

/** {@code POST /api/v1/searches} over HTTP: every status of C1, and the errors field by field. */
class SearchControllerIntegrationTest extends ServiceTest {

    @Test
    void answersAValidSearchInTheC1ShapeWithoutAnyToken() {
        HttpResponse<String> response = search(validSearch());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("X-Correlation-Id")).contains(CORRELATION_ID);
        assertThat(OpenApiContract.validate("public-search.yaml", "SearchResult", response.body()))
                .isEmpty();
        JsonNode result = json(response);
        assertThat(result.path("status").asString()).isEqualTo("COMPLETE");
        assertThat(result.path("searchId").asString()).isNotBlank();
        JsonNode provider = result.path("providers").path(0);
        assertThat(provider.path("provider").asString()).isEqualTo("IGNAV");
        assertThat(provider.path("status").asString()).isEqualTo("OK");
        assertThat(provider.path("offers").asInt()).isEqualTo(2);
        assertThat(provider.path("fromCache").asBoolean()).isFalse();
        JsonNode offer = result.path("offers").path(0);
        assertThat(offer.path("price").toString()).isEqualTo("{\"amount\":\"1000.00\",\"currency\":\"USD\"}");
        assertThat(offer.path("approximatePrice").asBoolean()).isFalse();
        assertThat(offer.path("slices")
                        .path(0)
                        .path("segments")
                        .path(0)
                        .path("departure")
                        .asString())
                .isEqualTo("2027-01-20T15:35");
        assertThat(offer.has("tags")).isFalse();
    }

    @Test
    void forwardsTheCorrelationIdAndTheTraceToTheAdapter() {
        search(validSearch());

        ADAPTER.verify(postRequestedFor(urlEqualTo(ADAPTER_PATH))
                .withHeader("X-Correlation-Id", equalTo(CORRELATION_ID))
                .withHeader("traceparent", matching("^00-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}$")));
    }

    @Test
    void reportsEveryInvalidFieldAtOnceAndCallsNothing() {
        JsonNode problem = assertProblem(search("""
                {"origin":"bogota","destination":7,"departureDate":"2027-02-30","returnDate":[],\
                "passengers":{"adults":"one","children":-1},"cabin":null,"currency":"GBP","extra":true}"""), 400, "/problems/validation");

        assertThat(fields(problem))
                .containsExactlyInAnyOrder(
                        "origin",
                        "destination",
                        "departureDate",
                        "returnDate",
                        "passengers.adults",
                        "passengers.children",
                        "cabin",
                        "currency");
        assertThat(problem.toString()).doesNotContain("bogota", "GBP");
        assertThat(ADAPTER.getAllServeEvents()).isEmpty();
        assertThat(redis.hasKey("quota:IGNAV")).isFalse();
    }

    @Test
    void anEmptyObjectReportsEveryRequiredField() {
        JsonNode problem = assertProblem(search("{}"), 400, "/problems/validation");

        assertThat(fields(problem))
                .containsExactlyInAnyOrder("origin", "destination", "departureDate", "passengers", "cabin", "currency");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{not json", "[]", "\"text\"", "null", "{\"origin\":"})
    void aBodyThatIsNotAnObjectAnswers400WithoutFields(String body) {
        JsonNode problem = assertProblem(search(body), 400, "/problems/validation");

        assertThat(problem.has("errors")).isFalse();
    }

    @Test
    void anotherMediaTypeAnswers400() {
        HttpResponse<String> response = send(request("/api/v1/searches")
                .header("Content-Type", "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString(validSearch())));

        assertProblem(response, 400, "/problems/validation");
    }

    @Test
    void aBodyOverSixteenKilobytesAnswers413WithAndWithoutADeclaredLength() {
        String padded = validSearch().substring(0, validSearch().length() - 1) + ",\"padding\":\"";
        String limit = padded + "x".repeat(16 * 1024 - padded.length() - 2) + "\"}";
        String over = limit + " ";

        assertThat(search(limit).statusCode()).isEqualTo(200);
        assertProblem(search(over), 413, "/problems/payload-too-large");
        assertProblem(chunked(over), 413, "/problems/payload-too-large");
        assertThat(chunked(validSearch()).statusCode()).isEqualTo(200);
    }

    @Test
    void answers503WhenTheProviderFails() {
        adapterAnswers(aResponse().withStatus(502).withBody("{\"detail\":\"secret detail of the provider\"}"));

        HttpResponse<String> response = search(validSearch());

        assertProblem(response, 503, "/problems/no-provider-available");
        assertThat(response.body()).doesNotContain("secret detail");
    }

    @Test
    void answersPartialWithoutOffersWhenTheQuotaIsUsedUp() {
        redis.opsForHash().put("quota:IGNAV", "lifetime", "900");

        HttpResponse<String> response = search(validSearch());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(OpenApiContract.validate("public-search.yaml", "SearchResult", response.body()))
                .isEmpty();
        assertThat(json(response).path("status").asString()).isEqualTo("PARTIAL");
        assertThat(json(response).path("providers").path(0).path("status").asString())
                .isEqualTo("SKIPPED_QUOTA");
        assertThat(json(response).path("offers")).isEmpty();
        assertThat(ADAPTER.getAllServeEvents()).isEmpty();
    }

    private HttpResponse<String> chunked(String body) {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        return send(request("/api/v1/searches")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(bytes))));
    }

    private static List<String> fields(JsonNode problem) {
        return StreamSupport.stream(problem.path("errors").spliterator(), false)
                .map(error -> error.path("field").asString())
                .toList();
    }
}
