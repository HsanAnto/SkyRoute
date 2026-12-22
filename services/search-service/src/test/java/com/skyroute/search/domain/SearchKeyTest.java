package com.skyroute.search.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** BR4.2: two searches share a key only when every parameter is equal. */
class SearchKeyTest {

    private static final LocalDate DEPARTURE = LocalDate.of(2027, 1, 21);
    private static final SearchRequest BASE =
            request("BOG", "MAD", DEPARTURE, null, new Passengers(1, 0, 0), Cabin.ECONOMY, Currency.USD);

    @Test
    void equalSearchesHaveTheSameFingerprintOf64HexadecimalCharacters() {
        SearchRequest same =
                request("BOG", "MAD", DEPARTURE, null, new Passengers(1, 0, 0), Cabin.ECONOMY, Currency.USD);

        assertThat(new SearchKey(Provider.IGNAV, same).fingerprint())
                .isEqualTo(new SearchKey(Provider.IGNAV, BASE).fingerprint())
                .matches("^[0-9a-f]{64}$");
    }

    @ParameterizedTest
    @MethodSource("otherSearches")
    void anyDifferentFieldGivesAnotherFingerprint(SearchRequest other) {
        assertThat(new SearchKey(Provider.IGNAV, other).fingerprint())
                .isNotEqualTo(new SearchKey(Provider.IGNAV, BASE).fingerprint());
    }

    static Stream<SearchRequest> otherSearches() {
        Passengers one = new Passengers(1, 0, 0);
        return Stream.of(
                request("SCL", "MAD", DEPARTURE, null, one, Cabin.ECONOMY, Currency.USD),
                request("BOG", "SCL", DEPARTURE, null, one, Cabin.ECONOMY, Currency.USD),
                request("MAD", "BOG", DEPARTURE, null, one, Cabin.ECONOMY, Currency.USD),
                request("BOG", "MAD", DEPARTURE.plusDays(1), null, one, Cabin.ECONOMY, Currency.USD),
                request("BOG", "MAD", DEPARTURE, DEPARTURE, one, Cabin.ECONOMY, Currency.USD),
                request("BOG", "MAD", DEPARTURE, null, new Passengers(2, 0, 0), Cabin.ECONOMY, Currency.USD),
                request("BOG", "MAD", DEPARTURE, null, new Passengers(1, 1, 0), Cabin.ECONOMY, Currency.USD),
                request("BOG", "MAD", DEPARTURE, null, new Passengers(1, 0, 1), Cabin.ECONOMY, Currency.USD),
                request("BOG", "MAD", DEPARTURE, null, one, Cabin.FIRST, Currency.USD),
                request("BOG", "MAD", DEPARTURE, null, one, Cabin.ECONOMY, Currency.EUR));
    }

    @Test
    void anotherProviderGivesAnotherFingerprint() {
        assertThat(new SearchKey(Provider.SERPAPI, BASE).fingerprint())
                .isNotEqualTo(new SearchKey(Provider.IGNAV, BASE).fingerprint());
    }

    private static SearchRequest request(
            String origin,
            String destination,
            LocalDate departure,
            LocalDate back,
            Passengers passengers,
            Cabin cabin,
            Currency currency) {
        return new SearchRequest(origin, destination, departure, back, passengers, cabin, currency);
    }
}
