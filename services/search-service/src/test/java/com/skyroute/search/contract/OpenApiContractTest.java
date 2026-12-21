package com.skyroute.search.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** Guards against a validator that accepts everything, and checks the C2 fixture the tests rely on. */
class OpenApiContractTest {

    @Test
    void rejectsAResultWithAFloatingPointPrice() {
        String json = """
                {"searchId":"s","status":"COMPLETE","providers":[],"offers":[{"offerId":"stub_1","provider":"IGNAV",\
                "itineraryKey":"k","price":{"amount":1000.0,"currency":"USD"},"bookingType":"REDIRECT",\
                "slices":[{"origin":"BOG","destination":"MAD","durationMinutes":1,"stops":0,"segments":[]}]}]}""";

        assertThat(OpenApiContract.validate("public-search.yaml", "SearchResult", json))
                .isNotEmpty();
    }

    @Test
    void theAdapterFixtureConformsToC2() throws IOException {
        String fixture;
        try (var in = getClass().getResourceAsStream("/adapter/ignav-two-offers.json")) {
            fixture = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }

        assertThat(OpenApiContract.validate("provider-internal.yaml", "ProviderSearchResult", fixture))
                .isEmpty();
    }
}
