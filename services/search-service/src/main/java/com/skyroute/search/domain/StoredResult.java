package com.skyroute.search.domain;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The usable offers one provider returned for one {@link SearchKey}, in the provider's own currency.
 *
 * @param storingId new every time the search is stored, so that a link never answers for the tokens of another storing
 * @param expiresAt when it ends, and with it every link looked up for its offers
 * @param passengers who the prices are for
 * @param offers may be empty
 */
public record StoredResult(String storingId, Instant expiresAt, Passengers passengers, List<ProviderOffer> offers) {

    public StoredResult {
        Objects.requireNonNull(storingId, "storingId");
        Objects.requireNonNull(expiresAt, "expiresAt");
        offers = List.copyOf(offers);
    }

    public Optional<ProviderOffer> offer(String providerOfferId) {
        return offers.stream()
                .filter(offer -> offer.providerOfferId().equals(providerOfferId))
                .findFirst();
    }
}
