package com.skyroute.ignav.domain;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * The offers of an answer: one for each ID, and at most 200, so that a stored search with the longest tokens fits in
 * its limit of 1 MB (BR3.4, BR3.8).
 *
 * @param offers in the order of Ignav
 * @param repeated offers left out because a cheaper one has the same flights
 * @param overLimit offers left out because of the limit
 */
public record OfferSelection(List<ProviderOffer> offers, int repeated, int overLimit) {

    public static final int MAX_OFFERS = 200;

    public OfferSelection {
        offers = List.copyOf(offers);
    }

    public static OfferSelection of(List<ProviderOffer> received) {
        Map<String, ProviderOffer> byId = new LinkedHashMap<>();
        for (ProviderOffer offer : received) {
            ProviderOffer kept = byId.get(offer.providerOfferId());
            if (kept == null) {
                byId.put(offer.providerOfferId(), offer);
            } else if (isCheaper(offer.price(), kept.price())) {
                byId.remove(offer.providerOfferId());
                byId.put(offer.providerOfferId(), offer); // now at its own place in the order
            }
        }
        List<ProviderOffer> unique = List.copyOf(byId.values());
        List<ProviderOffer> selected = unique.size() <= MAX_OFFERS ? unique : select(unique);
        return new OfferSelection(selected, received.size() - unique.size(), unique.size() - selected.size());
    }

    /** Prices in different currencies are not compared: this service has no exchange rates. */
    private static boolean isCheaper(Money price, Money than) {
        return price.currency().equals(than.currency()) && price.amount().compareTo(than.amount()) < 0;
    }

    private static List<ProviderOffer> select(List<ProviderOffer> offers) {
        boolean oneCurrency = offers.stream()
                        .map(offer -> offer.price().currency())
                        .distinct()
                        .count()
                == 1;
        if (!oneCurrency) {
            return offers.subList(0, MAX_OFFERS);
        }
        return IntStream.range(0, offers.size())
                .boxed()
                .sorted(Comparator.comparing(index -> offers.get(index).price().amount()))
                .limit(MAX_OFFERS)
                .sorted()
                .map(offers::get)
                .toList();
    }
}
