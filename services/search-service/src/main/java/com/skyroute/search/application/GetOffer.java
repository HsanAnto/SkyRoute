package com.skyroute.search.application;

import com.skyroute.search.domain.Offer;
import com.skyroute.search.domain.OfferId;
import com.skyroute.search.domain.OfferView;
import com.skyroute.search.domain.PassengerCounts;
import com.skyroute.search.domain.PriceConverter;
import com.skyroute.search.domain.ProviderProfile;
import com.skyroute.search.domain.StoredResult;
import java.util.Set;

/** Offer details from the stored search, with no provider call (WF3). */
public class GetOffer {

    private final ProviderProfile profile;
    private final StoredResultsPort results;
    private final RatesPort rates;

    public GetOffer(ProviderProfile profile, StoredResultsPort results, RatesPort rates) {
        this.profile = profile;
        this.results = results;
        this.rates = rates;
    }

    /**
     * The request as sent, before any rule was checked.
     *
     * @param wrongType names of the parameters that were present but not readable
     */
    public record Query(String offerId, String currency, PassengerCounts passengers, Set<String> wrongType) {}

    /**
     * @throws com.skyroute.search.domain.InvalidRequestException if a parameter breaks a rule
     * @throws OfferNotFoundException if the text is not an offer ID of the active provider
     * @throws OfferGoneException if the offer is no longer stored, or was stored for other passengers
     * @throws StoreUnavailableException if the store does not answer
     */
    public Offer get(Query query) {
        OfferView view = OfferView.of(query.currency(), query.passengers(), query.wrongType());
        OfferId id = OfferId.read(query.offerId())
                .filter(read -> read.provider() == profile.provider() && read.searchFingerprint() != null)
                .orElseThrow(OfferNotFoundException::new);
        StoredResult stored = results.read(id.provider(), id.searchFingerprint())
                .filter(result -> result.passengers().equals(view.passengers()))
                .orElseThrow(OfferGoneException::new);
        return stored.offer(id.providerOfferId())
                .map(offer -> Offer.show(
                        offer,
                        id.provider(),
                        id.searchFingerprint(),
                        view.currency(),
                        new PriceConverter(rates.rates()),
                        true))
                .orElseThrow(OfferGoneException::new);
    }
}
