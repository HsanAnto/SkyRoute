package com.skyroute.ignav.application;

import com.skyroute.ignav.domain.ProviderOffer;
import java.util.List;

/**
 * The C2 ProviderSearchResult of this adapter.
 *
 * @param provider always {@code IGNAV}
 * @param realCall {@code true} only for a real call to the Ignav API; {@code false} for the stand-in (ADR-002)
 * @param offers the mapped offers
 */
public record ProviderSearchResult(String provider, boolean realCall, List<ProviderOffer> offers) {

    public static final String IGNAV = "IGNAV";

    public ProviderSearchResult {
        offers = List.copyOf(offers);
    }
}
