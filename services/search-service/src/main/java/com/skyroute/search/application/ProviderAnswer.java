package com.skyroute.search.application;

import com.skyroute.search.domain.ProviderStatus;
import com.skyroute.search.domain.RawOffer;
import java.util.List;
import java.util.Objects;

/**
 * How a provider call ended. A failed call is an answer too, so that its reservation is always settled.
 *
 * @param callResult what the call was, for the quota
 * @param status {@code OK}, {@code TIMEOUT} or {@code ERROR}
 * @param reason why it failed, or {@code null}
 * @param offers what the provider sent, not checked yet
 */
public record ProviderAnswer(
        CallResult callResult, ProviderStatus status, OutcomeReason reason, List<RawOffer> offers) {

    public ProviderAnswer {
        Objects.requireNonNull(callResult, "callResult");
        Objects.requireNonNull(status, "status");
    }

    public static ProviderAnswer success(CallResult callResult, List<RawOffer> offers) {
        return new ProviderAnswer(callResult, ProviderStatus.OK, null, offers);
    }

    public static ProviderAnswer failure(CallResult callResult, ProviderStatus status, OutcomeReason reason) {
        return new ProviderAnswer(callResult, status, Objects.requireNonNull(reason, "reason"), List.of());
    }
}
