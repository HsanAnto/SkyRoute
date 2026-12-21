package com.skyroute.ignav.application;

import com.skyroute.ignav.domain.IgnavFlight;
import com.skyroute.ignav.domain.IgnavOfferMapper;
import com.skyroute.ignav.domain.InvalidIgnavOfferException;
import com.skyroute.ignav.domain.ProviderOffer;
import java.util.List;
import java.util.Objects;

/**
 * C2 search for Ignav: one call to Ignav, every itinerary mapped to a ProviderOffer. A failed call or an offer that
 * cannot be mapped fails the whole answer with a provider error; the caller (search-service) decides timeouts.
 */
public final class ProviderSearchUseCase {

    private final IgnavSearchPort ignav;
    private final IgnavOfferMapper mapper;
    private final boolean realApi;

    public ProviderSearchUseCase(IgnavSearchPort ignav, IgnavOfferMapper mapper, boolean realApi) {
        this.ignav = Objects.requireNonNull(ignav);
        this.mapper = Objects.requireNonNull(mapper);
        this.realApi = realApi;
    }

    /**
     * @throws ProviderErrorException when Ignav fails or answers an offer that cannot be mapped
     */
    public ProviderSearchResult search(ProviderSearchQuery query) {
        try {
            List<IgnavFlight> flights = ignav.search(query);
            List<ProviderOffer> offers =
                    flights.stream().map(mapper::toProviderOffer).toList();
            return new ProviderSearchResult(ProviderSearchResult.IGNAV, realApi, offers);
        } catch (IgnavUnavailableException | InvalidIgnavOfferException e) {
            throw new ProviderErrorException("Ignav failed: " + e.getMessage(), e);
        }
    }
}
