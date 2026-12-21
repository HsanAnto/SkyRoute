package com.skyroute.ignav.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Maps an Ignav itinerary to a C2 ProviderOffer: {@code REDIRECT}, price as a decimal string with its currency, one
 * slice built from the legs, and a provider offer ID prefixed {@code stub_} (phase 0: every offer comes from the
 * stand-in). Money is parsed as {@link BigDecimal}, never as floating point.
 */
public final class IgnavOfferMapper {

    public static final String STUB_PREFIX = "stub_";

    private static final Pattern DECIMAL = Pattern.compile("^[0-9]{1,15}(\\.[0-9]{1,2})?$");
    private static final Pattern CURRENCY = Pattern.compile("^[A-Z]{3}$");

    /**
     * @throws InvalidIgnavOfferException when the itinerary has no ID, no usable price or no legs
     */
    public ProviderOffer toProviderOffer(IgnavFlight flight) {
        if (flight == null || isBlank(flight.id())) {
            throw new InvalidIgnavOfferException("offer without id");
        }
        if (flight.legs() == null || flight.legs().isEmpty()) {
            throw new InvalidIgnavOfferException("offer " + flight.id() + " without legs");
        }
        return new ProviderOffer(
                STUB_PREFIX + flight.id(),
                priceOf(flight),
                ProviderOffer.REDIRECT,
                flight.deepLink(),
                List.of(sliceOf(flight)));
    }

    private static ProviderOffer.OfferPrice priceOf(IgnavFlight flight) {
        IgnavPrice price = flight.price();
        if (price == null || price.total() == null) {
            throw new InvalidIgnavOfferException("offer " + flight.id() + " without price");
        }
        if (!DECIMAL.matcher(price.total()).matches()) {
            throw new InvalidIgnavOfferException("offer " + flight.id() + " has a price that is not a decimal");
        }
        if (price.currency() == null || !CURRENCY.matcher(price.currency()).matches()) {
            throw new InvalidIgnavOfferException("offer " + flight.id() + " has no ISO 4217 currency");
        }
        String amount = new BigDecimal(price.total()).setScale(2).toPlainString();
        return new ProviderOffer.OfferPrice(amount, price.currency());
    }

    private static ProviderOffer.OfferSlice sliceOf(IgnavFlight flight) {
        List<IgnavLeg> legs = flight.legs();
        List<ProviderOffer.OfferSegment> segments = legs.stream()
                .map(leg -> new ProviderOffer.OfferSegment(
                        leg.airline(),
                        leg.airlineName(),
                        leg.flightNumber(),
                        leg.from(),
                        leg.to(),
                        leg.departure(),
                        leg.arrival(),
                        leg.aircraft()))
                .toList();
        return new ProviderOffer.OfferSlice(
                legs.getFirst().from(), legs.getLast().to(), flight.durationMinutes(), legs.size() - 1, segments);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
