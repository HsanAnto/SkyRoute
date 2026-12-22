package com.skyroute.search.domain;

import static com.skyroute.search.domain.Airport.Size.LARGE;
import static com.skyroute.search.domain.Airport.Size.MEDIUM;
import static com.skyroute.search.domain.Airport.Size.SMALL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** BR1.1 to BR1.3: which airports match a query, and in which order. */
class AirportDirectoryTest {

    private static final List<Airport> AIRPORTS = List.of(
            new Airport("BOG", "El Dorado International Airport", "Bogotá", "Colombia", LARGE),
            new Airport("MDE", "José María Córdova International Airport", "Medellín", "Colombia", LARGE),
            new Airport("MAD", "Adolfo Suárez Madrid-Barajas Airport", "Madrid", "Spain", LARGE),
            new Airport("TOS", "Tromsø Airport", "Tromsø", "Norway", LARGE));

    @ParameterizedTest
    @CsvSource({
        "bog, BOG",
        "BOGOTA, BOG",
        "bogotá, BOG",
        "medell, MDE",
        "JOSE MARIA, MDE",
        "adolfo suarez, MAD",
        "tromso, TOS",
        "'  bog  ', BOG"
    })
    void matchesTheStartOfTheCodeCityOrNameWithoutCaseOrAccents(String query, String expected) {
        assertThat(codes(AIRPORTS, query)).containsExactly(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"dorado", "zzz", "otá"})
    void aMatchInTheMiddleDoesNotCount(String query) {
        assertThat(codes(AIRPORTS, query)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "b", "  b "})
    void aQueryUnderTwoCharactersGivesAnEmptyList(String query) {
        assertThat(codes(AIRPORTS, query)).isEmpty();
    }

    @Test
    void ordersByExactCodeThenCodePrefixThenCityThenName() {
        List<Airport> airports = List.of(
                new Airport("XXA", "Sana Field", "Alpha", "X", LARGE),
                new Airport("XXB", "Beta Airport", "San Diego", "X", LARGE),
                new Airport("SAN", "Exact Airport", "Gamma", "X", SMALL),
                new Airport("SAX", "Prefix Airport", "Delta", "X", LARGE));

        assertThat(codes(airports, "san")).containsExactly("SAN", "XXB", "XXA");
        assertThat(codes(airports, "sa")).containsExactly("SAX", "SAN", "XXB", "XXA");
    }

    @Test
    void ordersEqualMatchesBySizeThenCityThenCode() {
        List<Airport> airports = new ArrayList<>(List.of(
                new Airport("AAA", "One", "Santiago", "X", MEDIUM),
                new Airport("CCC", "Two", "Santiago", "X", LARGE),
                new Airport("BBB", "Three", "Santiago", "X", LARGE),
                new Airport("DDD", "Four", "Santa Fe", "X", LARGE)));

        assertThat(codes(airports, "sant")).containsExactly("DDD", "BBB", "CCC", "AAA");
        Collections.reverse(airports);
        assertThat(codes(airports, "sant")).containsExactly("DDD", "BBB", "CCC", "AAA");
    }

    @Test
    void ordersCitiesWithoutLookingAtTheirAccents() {
        List<Airport> airports = List.of(
                new Airport("XSV", "One", "Savannah", "X", LARGE),
                new Airport("GRU", "Two", "São Paulo", "X", LARGE),
                new Airport("SCL", "Three", "Santiago", "X", LARGE));

        assertThat(codes(airports, "sa")).containsExactly("SCL", "GRU", "XSV");
        assertThat(codes(airports, "s")).isEmpty();
    }

    @Test
    void returnsAtMostTen() {
        List<Airport> many = IntStream.range(0, 15)
                .mapToObj(i -> new Airport("Z" + (char) ('A' + i) + "Z", "Field", "Paris", "France", MEDIUM))
                .toList();

        assertThat(codes(many, "paris")).hasSize(10).doesNotHaveDuplicates().startsWith("ZAZ", "ZBZ");
    }

    @Test
    void showsAnAirportOnceWhenItMatchesInSeveralWaysAndKeepsTheLargerOfARepeatedCode() {
        List<Airport> airports = List.of(
                new Airport("MAD", "Old Field", "Madrid", "Spain", SMALL),
                new Airport("MAD", "Madrid Airport", "Madrid", "Spain", LARGE),
                new Airport("MAD", "Another", "Madrid", "Spain", LARGE));

        assertThat(new AirportDirectory(airports).suggest("mad"))
                .extracting(Airport::name)
                .containsExactly("Madrid Airport");
    }

    @Test
    void knowsItsAirportsAndRefusesToBeEmpty() {
        AirportDirectory directory = new AirportDirectory(AIRPORTS);

        assertThat(directory.contains("BOG")).isTrue();
        assertThat(directory.contains("bog")).isFalse();
        assertThat(directory.contains("ZZZ")).isFalse();
        assertThatIllegalArgumentException().isThrownBy(() -> new AirportDirectory(List.of()));
    }

    private static List<String> codes(List<Airport> airports, String query) {
        return new AirportDirectory(airports)
                .suggest(query).stream().map(Airport::iataCode).toList();
    }
}
