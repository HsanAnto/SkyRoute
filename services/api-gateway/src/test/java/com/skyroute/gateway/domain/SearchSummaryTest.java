package com.skyroute.gateway.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** BR7.2 and BR7.4: four agreed texts have a meaning, and anything else is unknown (NFR9.6). */
class SearchSummaryTest {

    @ParameterizedTest
    @CsvSource({
        "ONE_WAY;LIVE,      ONE_WAY,    LIVE",
        "ONE_WAY;STORED,    ONE_WAY,    STORED",
        "ROUND_TRIP;LIVE,   ROUND_TRIP, LIVE",
        "ROUND_TRIP;STORED, ROUND_TRIP, STORED"
    })
    void eachOfTheFourAgreedTextsHasItsTripTypeAndSource(String text, String tripType, String source) {
        SearchSummary summary = SearchSummary.of(List.of(text));

        assertThat(summary.toString()).isEqualTo(tripType + "_" + source);
        assertThat(summary.tripType().name()).isEqualTo(tripType);
        assertThat(summary.source().name()).isEqualTo(source);
    }

    @Test
    void aMissingHeaderIsUnknown() {
        assertUnknown(null);
        assertUnknown(List.of());
    }

    @Test
    void aRepeatedHeaderIsUnknownAlsoWithTheSameValueTwice() {
        assertUnknown(List.of("ONE_WAY;LIVE", "ROUND_TRIP;LIVE"));
        assertUnknown(List.of("ONE_WAY;LIVE", "ONE_WAY;LIVE"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                " ",
                "ONE_WAY",
                "one_way;live",
                "ONE_WAY; LIVE",
                " ONE_WAY;LIVE",
                "ONE_WAY;LIVE,ONE_WAY;LIVE",
                "ONE_WAY_LIVE",
                "ONE_WAY;UNKNOWN",
                "UNKNOWN;UNKNOWN",
                "UNKNOWN",
                "ONE_WAY;LIVE;STORED",
                "<script>"
            })
    void anyOtherTextIsUnknown(String text) {
        assertUnknown(List.of(text));
    }

    private static void assertUnknown(List<String> values) {
        SearchSummary summary = SearchSummary.of(values);

        assertThat(summary.tripType()).isEqualTo(SearchSummary.TripType.UNKNOWN);
        assertThat(summary.source()).isEqualTo(SearchSummary.Source.UNKNOWN);
    }
}
