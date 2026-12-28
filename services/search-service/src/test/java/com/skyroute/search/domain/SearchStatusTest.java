package com.skyroute.search.domain;

import static com.skyroute.search.domain.ProviderStatus.CIRCUIT_OPEN;
import static com.skyroute.search.domain.ProviderStatus.ERROR;
import static com.skyroute.search.domain.ProviderStatus.OK;
import static com.skyroute.search.domain.ProviderStatus.SKIPPED_QUOTA;
import static com.skyroute.search.domain.ProviderStatus.TIMEOUT;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** BR3.1: the status of a search for every kind of combination of outcomes; no status means 503. */
class SearchStatusTest {

    @ParameterizedTest
    @MethodSource("combinations")
    void followsTheOutcomesOfTheProviders(List<ProviderStatus> outcomes, SearchStatus expected) {
        if (expected == null) {
            assertThat(SearchStatus.of(outcomes)).isEmpty();
        } else {
            assertThat(SearchStatus.of(outcomes)).contains(expected);
        }
    }

    static Stream<Arguments> combinations() {
        return Stream.of(
                Arguments.of(List.of(OK), SearchStatus.COMPLETE),
                Arguments.of(List.of(OK, OK), SearchStatus.COMPLETE),
                Arguments.of(List.of(OK, TIMEOUT), SearchStatus.PARTIAL),
                Arguments.of(List.of(ERROR, OK), SearchStatus.PARTIAL),
                Arguments.of(List.of(OK, SKIPPED_QUOTA), SearchStatus.PARTIAL),
                Arguments.of(List.of(SKIPPED_QUOTA), SearchStatus.PARTIAL),
                Arguments.of(List.of(SKIPPED_QUOTA, SKIPPED_QUOTA), SearchStatus.PARTIAL),
                Arguments.of(List.of(TIMEOUT), null),
                Arguments.of(List.of(ERROR), null),
                Arguments.of(List.of(SKIPPED_QUOTA, ERROR), null),
                Arguments.of(List.of(OK, OK, OK), SearchStatus.COMPLETE),
                Arguments.of(List.of(OK, CIRCUIT_OPEN), SearchStatus.PARTIAL),
                Arguments.of(List.of(TIMEOUT, ERROR, OK), SearchStatus.PARTIAL),
                Arguments.of(List.of(SKIPPED_QUOTA, SKIPPED_QUOTA, OK), SearchStatus.PARTIAL),
                Arguments.of(List.of(CIRCUIT_OPEN), null),
                Arguments.of(List.of(SKIPPED_QUOTA, SKIPPED_QUOTA, CIRCUIT_OPEN), null),
                Arguments.of(List.of(TIMEOUT, ERROR, CIRCUIT_OPEN), null),
                Arguments.of(List.of(), null));
    }
}
