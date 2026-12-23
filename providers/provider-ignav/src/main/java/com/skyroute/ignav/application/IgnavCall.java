package com.skyroute.ignav.application;

import com.skyroute.ignav.domain.LeftOutReason;
import com.skyroute.ignav.domain.SafeLink;
import java.util.Map;

/**
 * What is recorded about one call. It has no token, link, key or text of Ignav (BR1.5).
 *
 * @param trip whether the trip has a way back
 * @param offers offers answered; 0 for a link
 * @param leftOut itineraries that did not become an offer
 * @param skippedLinks links refused by our check
 * @param status {@code null} when no status arrived
 * @param code {@code null} unless Ignav answered an error
 */
public record IgnavCall(
        Operation operation,
        TripType trip,
        boolean realCall,
        CallResult result,
        int offers,
        Map<LeftOutReason, Integer> leftOut,
        Map<SafeLink.Refusal, Integer> skippedLinks,
        Integer status,
        IgnavCode code) {

    public IgnavCall {
        leftOut = Map.copyOf(leftOut);
        skippedLinks = Map.copyOf(skippedLinks);
    }

    static IgnavCall search(
            IgnavAnswer<?> answer, TripType trip, CallResult result, int offers, Map<LeftOutReason, Integer> leftOut) {
        return new IgnavCall(
                Operation.SEARCH,
                trip,
                answer.realCall(),
                result,
                offers,
                leftOut,
                Map.of(),
                answer.status(),
                answer.code());
    }

    static IgnavCall bookingLink(
            IgnavAnswer<?> answer, TripType trip, CallResult result, Map<SafeLink.Refusal, Integer> skippedLinks) {
        return new IgnavCall(
                Operation.BOOKING_LINK,
                trip,
                answer.realCall(),
                result,
                0,
                Map.of(),
                skippedLinks,
                answer.status(),
                answer.code());
    }
}
