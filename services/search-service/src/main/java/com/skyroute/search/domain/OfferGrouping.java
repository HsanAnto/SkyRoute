package com.skyroute.search.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One card for the same flights, at the provider that sells them cheapest (BR4.1 to BR4.3). The result does not depend
 * on the order of the offers, except that the cards come in the order in which their flights were first seen.
 *
 * @param cards one offer for each flight, and one for each offer that cannot be compared
 * @param repeated offers left out because the same provider sells the same flights cheaper, by provider
 * @param notGrouped the cards whose carrier or flight number has an unusual form
 */
public record OfferGrouping(List<Offer> cards, Map<Provider, Integer> repeated, List<Offer> notGrouped) {

    /** The price as shown, an exact one before a converted one, then the offer ID (BR4.2). */
    private static final Comparator<Offer> CHEAPEST_FIRST = Comparator.comparing(
                    (Offer offer) -> offer.price().amount())
            .thenComparing(Offer::approximatePrice)
            .thenComparing(offer -> offer.offerId().text());

    private static final Comparator<OtherSite> SITES_BY_PRICE =
            Comparator.comparing((OtherSite site) -> site.price().amount()).thenComparing(OtherSite::provider);

    public OfferGrouping {
        cards = List.copyOf(cards);
        repeated = Map.copyOf(repeated);
        notGrouped = List.copyOf(notGrouped);
    }

    public static OfferGrouping of(List<Offer> offers) {
        Map<String, List<Offer>> flights = new LinkedHashMap<>();
        List<Offer> notGrouped = new ArrayList<>();
        for (Offer offer : offers) {
            if (ItineraryKey.comparable(offer.slices())) {
                flights.computeIfAbsent(offer.itineraryKey(), key -> new ArrayList<>())
                        .add(offer);
            } else {
                notGrouped.add(offer);
            }
        }
        List<Offer> cards = new ArrayList<>();
        Map<Provider, Integer> repeated = new EnumMap<>(Provider.class);
        flights.values().forEach(sameFlights -> cards.add(card(sameFlights, repeated)));
        cards.addAll(notGrouped);
        return new OfferGrouping(cards, repeated, notGrouped);
    }

    private static Offer card(List<Offer> sameFlights, Map<Provider, Integer> repeated) {
        List<Offer> cheapestFirst = sameFlights.stream().sorted(CHEAPEST_FIRST).toList();
        Offer card = cheapestFirst.getFirst();
        Set<Provider> shown = EnumSet.of(card.provider());
        List<OtherSite> others = new ArrayList<>();
        for (Offer offer : cheapestFirst.subList(1, cheapestFirst.size())) {
            if (shown.add(offer.provider())) {
                others.add(OtherSite.of(offer));
            } else {
                repeated.merge(offer.provider(), 1, Integer::sum);
            }
        }
        others.sort(SITES_BY_PRICE);
        return card.alsoAvailableAt(others);
    }

    /** Offers of a provider in the answer, on a card or as another site of one (BR3.2). */
    public int shownOffers(Provider provider) {
        return (int) cards.stream()
                .filter(card -> card.provider() == provider
                        || card.alsoAvailableAt().stream().anyMatch(site -> site.provider() == provider))
                .count();
    }
}
