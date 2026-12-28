package com.skyroute.search.support;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static com.skyroute.search.support.SiteAnswers.AIR_ID;
import static com.skyroute.search.support.SiteAnswers.airOffer;
import static com.skyroute.search.support.SiteAnswers.airOffers;
import static com.skyroute.search.support.SiteAnswers.ok;
import static com.skyroute.search.support.SiteAnswers.serpApiOffers;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.client.WireMock;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The whole service with its three sites, each a WireMock of its own, with the offers of {@link SiteAnswers}.
 */
public abstract class ThreeSitesTest extends ServiceTest {

    protected static final WireMockServer SERPAPI = started();
    protected static final WireMockServer SKYROUTE_AIR = started();

    private static WireMockServer started() {
        WireMockServer server = new WireMockServer(options().dynamicPort());
        server.start();
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop));
        return server;
    }

    @DynamicPropertySource
    static void otherSites(DynamicPropertyRegistry registry) {
        registry.add("PROVIDER_SERPAPI_ACTIVE", () -> "true");
        registry.add("PROVIDER_SERPAPI_URL", SERPAPI::baseUrl);
        registry.add("PROVIDER_SKYROUTE_AIR_ACTIVE", () -> "true");
        registry.add("PROVIDER_SKYROUTE_AIR_URL", SKYROUTE_AIR::baseUrl);
    }

    @BeforeEach
    void allSitesAnswer() {
        SERPAPI.resetAll();
        SKYROUTE_AIR.resetAll();
        redis.delete("quota:SERPAPI");
        answers(SERPAPI, serpApiOffers());
        answers(SKYROUTE_AIR, airOffers());
        SKYROUTE_AIR.stubFor(
                WireMock.get(urlPathEqualTo("/internal/v1/offers/" + AIR_ID)).willReturn(ok(airOffer("1250.00"))));
    }

    protected static void answers(WireMockServer site, ResponseDefinitionBuilder answer) {
        site.stubFor(WireMock.post(urlEqualTo(ADAPTER_PATH)).willReturn(answer));
    }

    /** Every address of the site answers with this status and a text that must never be shown. */
    protected static void fails(WireMockServer site, int status) {
        site.resetAll();
        site.stubFor(any(anyUrl())
                .willReturn(aResponse().withStatus(status).withBody("{\"detail\":\"marker-internal-text\"}")));
    }
}
