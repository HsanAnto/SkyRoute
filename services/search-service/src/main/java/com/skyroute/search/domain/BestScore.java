package com.skyroute.search.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;

/**
 * Compares the offers of one answer with the best price, duration and stops among them; lower is better (BR5.3). Each
 * part is compared with the best value and not with the worst, so one very expensive offer changes no other score.
 */
public final class BestScore {

    private static final int DECIMALS = 6;

    private final BestWeights weights;
    private final BigDecimal lowestPrice;
    private final int shortestMinutes;
    private final int fewestStops;

    private BestScore(BestWeights weights, BigDecimal lowestPrice, int shortestMinutes, int fewestStops) {
        this.weights = weights;
        this.lowestPrice = lowestPrice;
        this.shortestMinutes = shortestMinutes;
        this.fewestStops = fewestStops;
    }

    /** @param offers at least one */
    static BestScore among(List<Offer> offers, BestWeights weights) {
        return new BestScore(
                weights,
                offers.stream()
                        .map(BestScore::price)
                        .min(Comparator.naturalOrder())
                        .orElseThrow(),
                offers.stream().mapToInt(Offer::totalMinutes).min().orElseThrow(),
                offers.stream().mapToInt(Offer::totalStops).min().orElseThrow());
    }

    /** Best first, then the earlier departure, then the offer ID, so that equal answers have the same order (BR5.4). */
    public static List<Offer> order(List<Offer> offers, BestWeights weights) {
        if (offers.isEmpty()) {
            return List.of();
        }
        BestScore scores = among(offers, weights);
        record Scored(Offer offer, BigDecimal score, String id) {}
        return offers.stream()
                .map(offer ->
                        new Scored(offer, scores.of(offer), offer.offerId().text()))
                .sorted(Comparator.comparing(Scored::score)
                        .thenComparing(scored -> scored.offer().departure())
                        .thenComparing(Scored::id))
                .map(Scored::offer)
                .toList();
    }

    BigDecimal of(Offer offer) {
        return part(weights.price(), price(offer), lowestPrice)
                .add(part(weights.duration(), offer.totalMinutes(), shortestMinutes))
                .add(part(weights.stops(), 1 + offer.totalStops(), 1 + fewestStops));
    }

    /** A price that rounds to 0 counts as the smallest amount of its currency, because nothing can be divided by 0. */
    private static BigDecimal price(Offer offer) {
        BigDecimal amount = offer.price().amount();
        return amount.signum() == 0 ? BigDecimal.ONE.movePointLeft(amount.scale()) : amount;
    }

    private static BigDecimal part(int weight, int value, int best) {
        return part(weight, BigDecimal.valueOf(value), BigDecimal.valueOf(best));
    }

    private static BigDecimal part(int weight, BigDecimal value, BigDecimal best) {
        return BigDecimal.valueOf(weight).multiply(value.divide(best, DECIMALS, RoundingMode.HALF_EVEN));
    }
}
