package com.skyroute.search.application;

import com.skyroute.search.application.ProviderSearchPort.CallPlace;
import com.skyroute.search.domain.Offer;
import com.skyroute.search.domain.OfferId;
import com.skyroute.search.domain.OfferScreening;
import com.skyroute.search.domain.OfferView;
import com.skyroute.search.domain.PassengerCounts;
import com.skyroute.search.domain.PriceConverter;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderOffer;
import com.skyroute.search.domain.RawOffer;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Offer details (WF3): from the stored search, with no provider call, or from the provider itself when its results are
 * never stored.
 */
public class GetOffer {

    private final Map<Provider, Site> sites;
    private final StoredResultsPort results;
    private final RatesPort rates;

    /** @param sites the active providers */
    public GetOffer(Collection<Site> sites, StoredResultsPort results, RatesPort rates) {
        this.sites = Site.byProvider(sites);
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
     * @throws OfferNotFoundException if the text is not an offer ID of an active provider
     * @throws OfferGoneException if the offer is no longer stored or sold, or was stored for other passengers
     * @throws StoreUnavailableException if the store does not answer
     * @throws NoProviderAvailableException if the provider was asked and failed
     */
    public Offer get(Query query) {
        OfferView view = OfferView.of(query.currency(), query.passengers(), query.wrongType());
        OfferId id = OfferId.read(query.offerId()).orElseThrow(OfferNotFoundException::new);
        Site site = sites.get(id.provider());
        // Only the ID of an offer whose search can be stored names that search.
        if (site == null || site.profile().stored() != (id.searchFingerprint() != null)) {
            throw new OfferNotFoundException();
        }
        ProviderOffer offer = site.profile().stored() ? fromTheStore(id, view) : live(site, id, view);
        return Offer.show(
                offer,
                id.provider(),
                id.searchFingerprint(),
                view.currency(),
                new PriceConverter(rates.rates()),
                site.profile().stored());
    }

    private ProviderOffer fromTheStore(OfferId id, OfferView view) {
        return results.read(id.provider(), id.searchFingerprint())
                .filter(result -> result.passengers().equals(view.passengers()))
                .flatMap(result -> result.offer(id.providerOfferId()))
                .orElseThrow(OfferGoneException::new);
    }

    /** One call, neither repeated nor told to the circuit (BR8.1). */
    private ProviderOffer live(Site site, OfferId id, OfferView view) {
        LiveCheck check;
        try (CallPlace place = site.port().takePlace().orElseThrow(NoProviderAvailableException::new)) {
            check = place.liveOffer(
                    id.providerOfferId(),
                    view.passengers(),
                    new UnmeteredCall(site.profile()),
                    site.profile().timeBudget());
        }
        return switch (check.state()) {
            case FOUND -> usable(id, check.offer());
            case GONE -> throw new OfferGoneException();
            case FAILED -> throw new NoProviderAvailableException();
        };
    }

    /** The same checks as in a search; an answer about another offer is no answer. */
    private ProviderOffer usable(OfferId id, RawOffer raw) {
        return OfferScreening.screen(id.provider(), List.of(raw), rates.rates()).usable().stream()
                .filter(offer -> offer.providerOfferId().equals(id.providerOfferId()))
                .findFirst()
                .orElseThrow(NoProviderAvailableException::new);
    }
}
