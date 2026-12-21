package com.skyroute.ignav.contract;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Guards against a validator that accepts everything. */
class OpenApiContractTest {

    @Test
    void rejectsAResultWithAFloatingPointPrice() {
        String json = """
                {"provider":"IGNAV","realCall":false,"offers":[{"providerOfferId":"stub_1",\
                "price":{"amount":1000.0,"currency":"USD"},"bookingType":"REDIRECT",\
                "slices":[{"origin":"BOG","destination":"MAD","durationMinutes":1,"stops":0,"segments":[]}]}]}""";

        assertThat(OpenApiContract.validate("provider-internal.yaml", "ProviderSearchResult", json))
                .isNotEmpty();
    }

    @Test
    void acceptsAnEmptyResult() {
        assertThat(OpenApiContract.validate(
                        "provider-internal.yaml",
                        "ProviderSearchResult",
                        "{\"provider\":\"IGNAV\",\"realCall\":false,\"offers\":[]}"))
                .isEmpty();
    }
}
