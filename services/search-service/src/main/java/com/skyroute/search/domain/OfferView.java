package com.skyroute.search.domain;

import java.util.Map;
import java.util.Set;

/**
 * How the traveler wants to see one offer: the parameters of the offer details (BR2.5, BR2.6).
 *
 * @param currency currency of the price
 * @param passengers who the offer is for
 */
public record OfferView(Currency currency, Passengers passengers) {

    // The query has no parameter for the total, so it is reported on the only required count.
    private static final Map<Passengers.Count, String> NAMES = Map.of(
            Passengers.Count.ADULTS, "adults",
            Passengers.Count.CHILDREN, "children",
            Passengers.Count.INFANTS, "infants",
            Passengers.Count.TOTAL, "adults");

    /**
     * @param wrongType names of the parameters that were present but not readable
     * @throws InvalidRequestException with one entry per broken rule, named as the query parameter
     */
    public static OfferView of(String currency, PassengerCounts passengers, Set<String> wrongType) {
        InputCheck check = new InputCheck(wrongType);
        var checkedCurrency = check.currency(currency);
        check.passengers(passengers, NAMES);
        check.throwIfInvalid();
        return new OfferView(checkedCurrency.orElseThrow(), passengers.toPassengers());
    }
}
