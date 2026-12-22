package com.skyroute.gateway.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What a span may show of an address (NFR15.1, NFR15.2). */
class OfferPathTest {

    @ParameterizedTest
    @CsvSource({
        "/api/v1/airports?query=zzmarker, /api/v1/airports",
        "http://search-service:8081/api/v1/airports?query=a?b&query=c, http://search-service:8081/api/v1/airports",
        "/api/v1/airports/?query=zzmarker, /api/v1/airports/",
        "/api/v1/offers/some-id/booking-link, /api/v1/offers/{offerId}",
        "/api/v1/offers/some-id?currency=USD, /api/v1/offers/{offerId}",
        // Everything else stays as it is.
        "/api/v1/airports, /api/v1/airports",
        "/api/v1/searches?page=2, /api/v1/searches?page=2",
        "search-service, search-service",
    })
    void showsAddressesWithoutOfferIdsAndTypedText(String address, String shown) {
        assertThat(OfferPath.forTraces(address)).isEqualTo(shown);
    }

    @ParameterizedTest
    @CsvSource({
        "/api/v1/airports, true",
        "/api/v1/airports/, true",
        "/api/v1/offers/some-id, true",
        "/api/v1/offers/some-id/booking-link, true",
        "/api/v1/searches, false",
        "/api/v1/airports-other, false",
    })
    void knowsWhichAddressesCanHoldSomethingPrivate(String path, boolean expected) {
        assertThat(OfferPath.isPrivate(path)).isEqualTo(expected);
    }
}
