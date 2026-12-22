package com.skyroute.search.domain;

import java.util.List;
import java.util.Optional;

/**
 * The usable offers one provider returned for one {@link SearchKey}, in the provider's own currency.
 *
 * @param passengers who the prices are for
 * @param offers may be empty
 */
public record StoredResult(Passengers passengers, List<ProviderOffer> offers) {

    public StoredResult {
        offers = List.copyOf(offers);
    }

    public Optional<ProviderOffer> offer(String providerOfferId) {
        return offers.stream()
                .filter(offer -> offer.providerOfferId().equals(providerOfferId))
                .findFirst();
    }
}
