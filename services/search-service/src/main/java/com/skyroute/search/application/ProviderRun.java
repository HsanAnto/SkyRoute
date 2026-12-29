package com.skyroute.search.application;

import com.skyroute.search.domain.LeftOutReason;
import com.skyroute.search.domain.OfferScreening;
import com.skyroute.search.domain.ProviderOffer;
import com.skyroute.search.domain.ProviderStatus;
import com.skyroute.search.domain.StoredResult;
import java.util.List;
import java.util.Map;

/**
 * What one provider gave for one search, after the unusable offers were left out.
 *
 * @param status the outcome
 * @param reason why there are no offers, or {@code null}
 * @param received offers the call brought, before any was left out; 0 without a call
 * @param offers the usable offers
 * @param leftOut offers left out, by reason
 * @param fromCache whether they come from a stored result
 * @param callResult what the call was, or {@code null} when there was none
 */
public record ProviderRun(
        ProviderStatus status,
        OutcomeReason reason,
        int received,
        List<ProviderOffer> offers,
        Map<LeftOutReason, Integer> leftOut,
        boolean fromCache,
        CallResult callResult) {

    static ProviderRun stored(StoredResult result) {
        return new ProviderRun(ProviderStatus.OK, null, 0, result.offers(), Map.of(), true, null);
    }

    static ProviderRun notCalled(ProviderStatus status, OutcomeReason reason) {
        return new ProviderRun(status, reason, 0, List.of(), Map.of(), false, null);
    }

    /** A provider that sent offers but none that can be used counts as failed (BR3.2). */
    static ProviderRun called(ProviderAnswer answer, OfferScreening.Result screened) {
        boolean noneUsable = !answer.offers().isEmpty() && screened.usable().isEmpty();
        return new ProviderRun(
                noneUsable ? ProviderStatus.ERROR : answer.status(),
                noneUsable ? OutcomeReason.NO_USABLE_OFFER : answer.reason(),
                answer.offers().size(),
                screened.usable(),
                screened.leftOut(),
                false,
                answer.callResult());
    }
}
