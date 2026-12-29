package com.skyroute.gateway.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** BR7.3 and BR7.4: the rows of "How the exchange ends" of the performance design. */
class SearchEndingTest {

    @ParameterizedTest
    @CsvSource({
        "200, ONE_WAY_LIVE,      ONE_WAY_LIVE,      true",
        "200, ROUND_TRIP_STORED, ROUND_TRIP_STORED, true",
        "200, UNKNOWN,           UNKNOWN,           true",
        "503, ROUND_TRIP_LIVE,   ROUND_TRIP_LIVE,   false",
        "503, UNKNOWN,           UNKNOWN,           false",
        "500, UNKNOWN,           UNKNOWN,           false",
        "500, ONE_WAY_LIVE,      UNKNOWN,           false",
        "504, ONE_WAY_LIVE,      UNKNOWN,           false"
    })
    void theHeaderCountsOnlyWithTheTwoStatusesOfAValidSearch(
            int status, SearchSummary received, SearchSummary recorded, boolean answered) {
        assertThat(SearchEnding.withStatus(status, received)).contains(new SearchEnding(recorded, answered));
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 403, 404, 405, 413, 429, 499})
    void aRefusedRequestIsNoSearch(int status) {
        assertThat(SearchEnding.withStatus(status, SearchSummary.ONE_WAY_LIVE)).isEmpty();
    }

    @Test
    void withoutAnAnswerOfTheServiceNothingIsKnown() {
        assertThat(SearchEnding.WITHOUT_ANSWER).isEqualTo(new SearchEnding(SearchSummary.UNKNOWN, false));
    }
}
