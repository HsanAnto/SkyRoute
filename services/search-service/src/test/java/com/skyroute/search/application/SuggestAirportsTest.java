package com.skyroute.search.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.skyroute.search.domain.Airport;
import com.skyroute.search.domain.AirportDirectory;
import com.skyroute.search.domain.FieldError;
import com.skyroute.search.domain.InvalidRequestException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** WF1: a missing or too long query is an error, a short one is not (BR1.3). */
class SuggestAirportsTest {

    private final AirportDirectory directory =
            new AirportDirectory(List.of(new Airport("BOG", "El Dorado", "Bogota", "Colombia", Airport.Size.LARGE)));
    private final SuggestAirports suggest = new SuggestAirports(() -> directory);

    @Test
    void suggestsTheMatchingAirports() {
        assertThat(suggest.suggest("bog")).extracting(Airport::iataCode).containsExactly("BOG");
        assertThat(suggest.suggest("b")).isEmpty();
        assertThat(suggest.suggest("x".repeat(60))).isEmpty();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "0123456789012345678901234567890123456789012345678901234567890")
    void aMissingOrTooLongQueryIsInvalid(String query) {
        InvalidRequestException invalid =
                catchThrowableOfType(InvalidRequestException.class, () -> suggest.suggest(query));

        assertThat(invalid.errors()).extracting(FieldError::field).containsExactly("query");
    }
}
