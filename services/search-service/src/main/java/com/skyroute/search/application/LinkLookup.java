package com.skyroute.search.application;

import com.skyroute.search.domain.BookingLink;
import com.skyroute.search.domain.PressOutcome;
import java.util.Objects;

/**
 * How the call for one booking link ended. A failed call is an answer too, so that its reservation is always settled
 * (BR5.5).
 *
 * @param callResult what the call was, for the quota
 * @param outcome {@code FOUND}, {@code NONE}, {@code GONE} or {@code FAILED}
 * @param link the link, only when it was found
 */
public record LinkLookup(CallResult callResult, PressOutcome outcome, BookingLink link) {

    public LinkLookup {
        Objects.requireNonNull(callResult, "callResult");
        Objects.requireNonNull(outcome, "outcome");
    }

    public static LinkLookup found(CallResult callResult, BookingLink link) {
        return new LinkLookup(success(callResult), PressOutcome.FOUND, Objects.requireNonNull(link, "link"));
    }

    /** The provider answered and has no suitable link. */
    public static LinkLookup none(CallResult callResult) {
        return new LinkLookup(success(callResult), PressOutcome.NONE, null);
    }

    /** The provider no longer knows the offer. That call was not charged, and it counts as a failed one. */
    public static LinkLookup gone() {
        return new LinkLookup(CallResult.FAILED, PressOutcome.GONE, null);
    }

    /** Every other end. The call may still have been charged, for example when its link is not secure. */
    public static LinkLookup failed(CallResult callResult) {
        return new LinkLookup(callResult, PressOutcome.FAILED, null);
    }

    private static CallResult success(CallResult callResult) {
        if (callResult == CallResult.FAILED || callResult == CallResult.NEVER_SENT) {
            throw new IllegalArgumentException("an answer with a result cannot be a failed call");
        }
        return callResult;
    }
}
