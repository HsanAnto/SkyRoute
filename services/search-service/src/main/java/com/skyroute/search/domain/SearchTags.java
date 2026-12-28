package com.skyroute.search.domain;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** The offers of one answer that stand out; one offer may have several tags (BR5.1, BR5.2, BR5.4). */
public record SearchTags(OfferId cheapest, OfferId fastest, OfferId best) {

    private static final Comparator<Offer> TIES = Comparator.comparingInt(Offer::totalStops)
            .thenComparing(Offer::departure)
            .thenComparing(offer -> offer.offerId().text());

    private static final Comparator<Offer> CHEAPEST =
            Comparator.comparing((Offer offer) -> offer.price().amount()).thenComparing(TIES);

    private static final Comparator<Offer> FASTEST =
            Comparator.comparingInt(Offer::totalMinutes).thenComparing(TIES);

    /**
     * @param bestFirst the offers in the order of {@link BestScore#order}
     * @return nothing when there are no offers (BR5.5)
     */
    public static Optional<SearchTags> of(List<Offer> bestFirst) {
        if (bestFirst.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new SearchTags(
                bestFirst.stream().min(CHEAPEST).orElseThrow().offerId(),
                bestFirst.stream().min(FASTEST).orElseThrow().offerId(),
                bestFirst.getFirst().offerId()));
    }
}
