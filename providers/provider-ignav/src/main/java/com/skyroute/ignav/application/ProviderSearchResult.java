package com.skyroute.ignav.application;

import com.skyroute.ignav.domain.ProviderOffer;
import java.util.List;

/**
 * The C2 ProviderSearchResult of this adapter.
 *
 * @param realCall {@code true} only for a call to the real Ignav; {@code false} for the stand-in (ADR-002)
 * @param offers the usable offers, at most 200, in the order of Ignav
 */
public record ProviderSearchResult(boolean realCall, List<ProviderOffer> offers) implements SearchOutcome {

    public ProviderSearchResult {
        offers = List.copyOf(offers);
    }
}
