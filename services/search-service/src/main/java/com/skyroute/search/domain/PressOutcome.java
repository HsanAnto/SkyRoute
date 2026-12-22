package com.skyroute.search.domain;

import java.util.Optional;
import java.util.stream.Stream;

/**
 * How a press on "Book on Ignav" ended. Each end decides what the traveler is told, what the waiting presses read in
 * the claim and how it is measured, so that these three cannot disagree (BR5.3 to BR5.7).
 */
public enum PressOutcome {
    /** Answered from a link that was already known. */
    STORED(Answer.LINK_RESULT, null, Measured.STORED),
    /** The lookup gave a link. */
    FOUND(Answer.LINK_RESULT, null, Measured.FOUND),
    /** There is no suitable link. */
    NONE(Answer.LINK_RESULT, null, Measured.NONE),
    /** A usage limit was reached. */
    PAUSED(Answer.PROVIDER_PAUSED, ClaimState.PAUSED, Measured.PAUSED),
    /** The search is no longer stored, or the provider no longer knows the offer. */
    GONE(Answer.OFFER_UNAVAILABLE, ClaimState.GONE, Measured.GONE),
    /** The lookup failed in any other way. */
    FAILED(Answer.NO_PROVIDER_AVAILABLE, ClaimState.FAILED, Measured.FAILED),
    /** Too many calls were running, so none was started. */
    NO_PLACE(Answer.NO_PROVIDER_AVAILABLE, ClaimState.NOT_STARTED, Measured.NOT_STARTED),
    /** The store did not answer, so no call was started. */
    STORE_DOWN(Answer.SERVICE_UNAVAILABLE, ClaimState.NOT_STARTED, Measured.NOT_STARTED);

    /** What the traveler is told: the link or that there is none, or one of the problems of C1. */
    public enum Answer {
        LINK_RESULT,
        PROVIDER_PAUSED,
        OFFER_UNAVAILABLE,
        NO_PROVIDER_AVAILABLE,
        SERVICE_UNAVAILABLE
    }

    /** The results that are counted (NFR11.11). */
    public enum Measured {
        STORED,
        FOUND,
        NONE,
        PAUSED,
        GONE,
        FAILED,
        NOT_STARTED
    }

    private final Answer answer;
    private final ClaimState claimState;
    private final Measured measured;

    PressOutcome(Answer answer, ClaimState claimState, Measured measured) {
        this.answer = answer;
        this.claimState = claimState;
        this.measured = measured;
    }

    public Answer answer() {
        return answer;
    }

    /** What the claim says afterwards; nothing when it is removed because the stored link answers instead. */
    public Optional<ClaimState> claimState() {
        return Optional.ofNullable(claimState);
    }

    public Measured measured() {
        return measured;
    }

    /**
     * The outcome of a press that reads the claim another press ended.
     *
     * @param answer what the holder answered; needed only for {@code NOT_STARTED}, which has two answers
     */
    public static PressOutcome ofEndedClaim(ClaimState state, Answer answer) {
        return Stream.of(values())
                .filter(outcome -> outcome.claimState == state)
                .filter(outcome -> state != ClaimState.NOT_STARTED || outcome.answer == answer)
                .findFirst()
                .orElse(FAILED);
    }
}
