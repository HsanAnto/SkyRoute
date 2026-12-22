package com.skyroute.search.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.search.domain.PressOutcome.Answer;
import com.skyroute.search.domain.PressOutcome.Measured;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** Every end of a press has one answer, one claim state and one measured result (BR5.3 to BR5.7). */
class PressOutcomeTest {

    @ParameterizedTest
    @CsvSource(
            value = {
                "STORED,     LINK_RESULT,           null,        STORED",
                "FOUND,      LINK_RESULT,           null,        FOUND",
                "NONE,       LINK_RESULT,           null,        NONE",
                "PAUSED,     PROVIDER_PAUSED,       PAUSED,      PAUSED",
                "GONE,       OFFER_UNAVAILABLE,     GONE,        GONE",
                "FAILED,     NO_PROVIDER_AVAILABLE, FAILED,      FAILED",
                "NO_PLACE,   NO_PROVIDER_AVAILABLE, NOT_STARTED, NOT_STARTED",
                "STORE_DOWN, SERVICE_UNAVAILABLE,   NOT_STARTED, NOT_STARTED"
            },
            nullValues = "null")
    void everyEndHasOneAnswerOneClaimStateAndOneMeasuredResult(
            PressOutcome outcome, Answer answer, ClaimState claim, Measured measured) {
        assertThat(outcome.answer()).isEqualTo(answer);
        assertThat(outcome.claimState().orElse(null)).isEqualTo(claim);
        assertThat(outcome.measured()).isEqualTo(measured);
    }

    @ParameterizedTest
    @EnumSource(
            value = PressOutcome.class,
            names = {"PAUSED", "GONE", "FAILED", "NO_PLACE", "STORE_DOWN"})
    void aPressThatReadsAnEndedClaimGivesTheOutcomeOfItsHolder(PressOutcome holder) {
        assertThat(PressOutcome.ofEndedClaim(holder.claimState().orElseThrow(), holder.answer()))
                .isEqualTo(holder);
    }

    @Test
    void anEndedClaimThatMakesNoSenseIsAFailedLookup() {
        assertThat(PressOutcome.ofEndedClaim(ClaimState.NOT_STARTED, null)).isEqualTo(PressOutcome.FAILED);
        assertThat(PressOutcome.ofEndedClaim(ClaimState.RUNNING, null)).isEqualTo(PressOutcome.FAILED);
    }

    @Test
    void aTokenIsPrintableAsciiOfAtMost2048CharactersAndHidesItself() {
        assertThat(BookingToken.of("marker-token").orElseThrow())
                .returns("marker-token", BookingToken::value)
                .hasToString("[hidden]");
        assertThat(BookingToken.of("t".repeat(2048))).isPresent();
        assertThat(BookingToken.of("t".repeat(2049))).isEmpty();
        assertThat(BookingToken.of(null)).isEmpty();
        assertThat(BookingToken.of(" ")).isEmpty();
        assertThat(BookingToken.of("vuelo-ñ")).isEmpty();
        assertThat(BookingToken.of("a\nb")).isEmpty();
    }
}
