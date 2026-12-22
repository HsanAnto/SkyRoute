package com.skyroute.search.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.skyroute.search.domain.BookingLink;
import com.skyroute.search.domain.PressOutcome;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/** Every end of a call has one outcome and one settlement (BR5.5). */
class LinkLookupTest {

    private static final BookingLink LINK = new BookingLink("https://www.example.com/book");

    @ParameterizedTest
    @MethodSource("lookups")
    void everyEndOfTheCallHasOneOutcomeAndOneSettlement(
            LinkLookup lookup, PressOutcome outcome, CallResult settlement) {
        assertThat(lookup.outcome()).isEqualTo(outcome);
        assertThat(lookup.callResult()).isEqualTo(settlement);
        assertThat(lookup.link() != null).isEqualTo(outcome == PressOutcome.FOUND);
    }

    static Stream<Arguments> lookups() {
        return Stream.of(
                Arguments.of(
                        LinkLookup.found(CallResult.SUCCESSFUL_REAL, LINK),
                        PressOutcome.FOUND,
                        CallResult.SUCCESSFUL_REAL),
                Arguments.of(LinkLookup.found(CallResult.SIMULATED, LINK), PressOutcome.FOUND, CallResult.SIMULATED),
                Arguments.of(LinkLookup.found(CallResult.UNCERTAIN, LINK), PressOutcome.FOUND, CallResult.UNCERTAIN),
                Arguments.of(
                        LinkLookup.none(CallResult.SUCCESSFUL_REAL), PressOutcome.NONE, CallResult.SUCCESSFUL_REAL),
                Arguments.of(LinkLookup.none(CallResult.SIMULATED), PressOutcome.NONE, CallResult.SIMULATED),
                Arguments.of(
                        LinkLookup.failed(CallResult.SUCCESSFUL_REAL), PressOutcome.FAILED, CallResult.SUCCESSFUL_REAL),
                Arguments.of(LinkLookup.failed(CallResult.SIMULATED), PressOutcome.FAILED, CallResult.SIMULATED),
                Arguments.of(LinkLookup.failed(CallResult.UNCERTAIN), PressOutcome.FAILED, CallResult.UNCERTAIN),
                Arguments.of(LinkLookup.failed(CallResult.FAILED), PressOutcome.FAILED, CallResult.FAILED),
                Arguments.of(LinkLookup.failed(CallResult.NEVER_SENT), PressOutcome.FAILED, CallResult.NEVER_SENT),
                Arguments.of(LinkLookup.gone(), PressOutcome.GONE, CallResult.FAILED));
    }

    @ParameterizedTest
    @EnumSource(
            value = CallResult.class,
            names = {"FAILED", "NEVER_SENT"})
    void aSuccessCannotBeSettledAsAFailedCall(CallResult result) {
        assertThatThrownBy(() -> LinkLookup.none(result)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LinkLookup.found(result, LINK)).isInstanceOf(IllegalArgumentException.class);
    }
}
