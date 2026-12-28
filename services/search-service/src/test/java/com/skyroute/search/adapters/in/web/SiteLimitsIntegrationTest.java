package com.skyroute.search.adapters.in.web;

import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.skyroute.search.support.SiteAnswers.ok;
import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.search.support.ThreeSitesTest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

/** Each kind of call keeps its own time limit, as configured, at a site whose links may take longer than its searches. */
@TestPropertySource(properties = {"PROVIDER_SERPAPI_TIMEOUT_MS=2100", "PROVIDER_LINK_TIMEOUT_MS=6000"})
class SiteLimitsIntegrationTest extends ThreeSitesTest {

    private static final int LONGER_THAN_A_SEARCH_MAY_TAKE = 3_000;

    @Test
    void aLinkMayTakeLongerThanASearchOfTheSameSite() {
        adapterAnswers(ok("{\"provider\":\"IGNAV\",\"realCall\":false,\"offers\":[]}"));
        answers(SERPAPI, ok(fixture("/adapter/ignav-two-offers.json").replace("IGNAV", "SERPAPI")));
        SERPAPI.stubFor(post(urlEqualTo(ADAPTER_LINK_PATH))
                .willReturn(ok("{\"provider\":\"SERPAPI\",\"available\":true,\"bookingLink\":\"" + LINK
                                + "\",\"latencyMs\":5,\"realCall\":false}")
                        .withFixedDelay(LONGER_THAN_A_SEARCH_MAY_TAKE)));
        JsonNode offer = json(search(validSearch()))
                .path("offers")
                .valueStream()
                .filter(each -> each.path("provider").asString().equals("SERPAPI"))
                .findFirst()
                .orElseThrow();

        HttpResponse<String> response = press(offer.path("offerId").asString());

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(json(response).path("bookingLink").asString()).isEqualTo(LINK);
        assertThat(redis.opsForHash().values("quota:SERPAPI"))
                .as("the simulated calls are given back")
                .isNotEmpty()
                .allMatch("0"::equals);
    }

    @Test
    void aSearchStillStopsAtItsOwnLimit() {
        answers(
                SERPAPI,
                ok("{\"provider\":\"SERPAPI\",\"realCall\":false,\"offers\":[]}")
                        .withFixedDelay(LONGER_THAN_A_SEARCH_MAY_TAKE));

        JsonNode serpApi = json(search(validSearch()))
                .path("providers")
                .valueStream()
                .filter(entry -> entry.path("provider").asString().equals("SERPAPI"))
                .findFirst()
                .orElseThrow();

        assertThat(serpApi.path("status").asString()).isEqualTo("TIMEOUT");
        assertThat(serpApi.path("latencyMs").asInt()).isBetween(2_100, LONGER_THAN_A_SEARCH_MAY_TAKE - 1);
    }
}
