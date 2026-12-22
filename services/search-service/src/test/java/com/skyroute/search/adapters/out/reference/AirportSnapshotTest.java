package com.skyroute.search.adapters.out.reference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.skyroute.search.domain.Airport;
import com.skyroute.search.domain.AirportDirectory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The bundled snapshot is complete, and a wrong one is reported with its file and line (BR1.4). */
class AirportSnapshotTest {

    @Test
    void theBundledSnapshotHoldsTheCommercialAirports() {
        AirportDirectory airports = new AirportSnapshot(AirportSnapshot.FILE).airports();

        assertThat(airports.size()).isEqualTo(4009);
        assertThat(airports.contains("BOG")).isTrue();
        assertThat(airports.contains("MAD")).isTrue();
        assertThat(airports.contains("SCL")).isTrue();
        assertThat(airports.suggest("bogota"))
                .first()
                .isEqualTo(new Airport(
                        "BOG", "El Dorado International Airport", "Bogota", "Colombia", Airport.Size.LARGE));
        assertThat(airports.suggest("sao paulo")).extracting(Airport::iataCode).contains("GRU", "CGH");
    }

    @ParameterizedTest
    @CsvSource({
        "/reference/absent.tsv,        not found",
        "/reference/empty.tsv,         has no airports",
        "/reference/wrong-columns.tsv, line 2: expected 5 columns",
        "/reference/wrong-code.tsv,    line 1: an airport code has three uppercase letters"
    })
    void aWrongSnapshotIsReportedWithItsFile(String file, String problem) {
        assertThatThrownBy(() -> new AirportSnapshot(file))
                .isInstanceOf(ReferenceDataException.class)
                .hasMessage(file + ": " + problem);
    }
}
