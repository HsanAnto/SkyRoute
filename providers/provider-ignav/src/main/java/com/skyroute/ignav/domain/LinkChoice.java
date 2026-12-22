package com.skyroute.ignav.domain;

import com.skyroute.ignav.domain.LinkCandidate.Direction;
import com.skyroute.ignav.domain.LinkCandidate.Precision;
import com.skyroute.ignav.domain.LinkCandidate.Seller;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The link given to the traveler (BR4.1): one purchase for the whole trip, the exact flight first, then the lowest
 * price in the currency of the itinerary, then the order of Ignav; the first that passes {@link SafeLink}.
 *
 * @param link {@code null} when no candidate is suitable
 * @param skipped how many better candidates were refused, by reason
 */
public record LinkChoice(SafeLink link, Map<SafeLink.Refusal, Integer> skipped) {

    public LinkChoice {
        skipped = Map.copyOf(skipped);
    }

    /**
     * @param currency the currency Ignav states for the itinerary, or {@code null}
     * @param slices directions of the trip, 1 or 2
     */
    public static LinkChoice of(List<LinkCandidate> candidates, String currency, int slices, boolean includeAgencies) {
        Set<Direction> trip = slices == 1 ? EnumSet.of(Direction.OUTBOUND) : EnumSet.allOf(Direction.class);
        List<LinkCandidate> suitable = candidates.stream()
                .filter(candidate -> candidate.legs().containsAll(trip))
                .filter(candidate -> includeAgencies || candidate.seller() == Seller.AIRLINE)
                .sorted(Comparator.comparing(
                                (LinkCandidate candidate) -> candidate.precision() != Precision.EXACT_FLIGHT)
                        .thenComparing(
                                candidate -> comparablePrice(candidate, currency),
                                Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        Map<SafeLink.Refusal, Integer> skipped = new EnumMap<>(SafeLink.Refusal.class);
        for (LinkCandidate candidate : suitable) {
            SafeLink.Checked checked = SafeLink.check(candidate.address());
            if (checked.link() != null) {
                return new LinkChoice(checked.link(), skipped);
            }
            skipped.merge(checked.refusal(), 1, Integer::sum);
        }
        return new LinkChoice(null, skipped);
    }

    private static BigDecimal comparablePrice(LinkCandidate candidate, String currency) {
        Money price = candidate.price();
        return price != null && price.currency().equals(currency) ? price.amount() : null;
    }
}
