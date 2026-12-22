package com.skyroute.ignav.application;

import com.skyroute.ignav.domain.LeftOutReason;
import com.skyroute.ignav.domain.SafeLink;
import java.util.Map;

/**
 * What is recorded about one call. It has no token, link, key or text of Ignav (BR1.5).
 *
 * @param offers offers answered; 0 for a link
 * @param leftOut itineraries that did not become an offer
 * @param skippedLinks links refused by our check
 * @param status {@code null} when no status arrived
 * @param code {@code null} unless Ignav answered an error
 */
public record IgnavCall(
        Operation operation,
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

    static IgnavCall search(IgnavAnswer<?> answer, CallResult result, int offers, Map<LeftOutReason, Integer> leftOut) {
        return new IgnavCall(
                Operation.SEARCH, answer.realCall(), result, offers, leftOut, Map.of(), answer.status(), answer.code());
    }

    static IgnavCall bookingLink(
            IgnavAnswer<?> answer, CallResult result, Map<SafeLink.Refusal, Integer> skippedLinks) {
        return new IgnavCall(
                Operation.BOOKING_LINK,
                answer.realCall(),
                result,
                0,
                Map.of(),
                skippedLinks,
                answer.status(),
                answer.code());
    }
}
