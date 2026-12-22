package com.skyroute.search.domain;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

/**
 * One bookable itinerary priced for the traveler (C1).
 *
 * @param offerId public ID
 * @param provider who sells it
 * @param itineraryKey the same for the same flights at any provider
 * @param price in the requested currency, for all passengers and all slices
 * @param approximatePrice true only when the price was converted
 * @param bookingType where it is booked
 * @param bookingLink the provider's booking page, or {@code null}
 * @param slices one or two directions
 */
public record Offer(
        OfferId offerId,
        Provider provider,
        String itineraryKey,
        Money price,
        boolean approximatePrice,
        BookingType bookingType,
        BookingLink bookingLink,
        List<Slice> slices) {

    /** By shown price, then local departure, then offer ID, so that the same input gives the same order (BR3.5). */
    public static final Comparator<Offer> SHOWN_ORDER = Comparator.comparing(
                    (Offer offer) -> offer.price().amount())
            .thenComparing(Offer::departure)
            .thenComparing(offer -> offer.offerId().text());

    /** Prices a provider's offer in the requested currency and gives it its public identity. */
    public static Offer show(
            ProviderOffer offer,
            Provider provider,
            String searchFingerprint,
            Currency currency,
            PriceConverter converter) {
        PriceConverter.ShownPrice shown = converter.convert(offer.price(), currency);
        return new Offer(
                new OfferId(provider, offer.providerOfferId(), searchFingerprint),
                provider,
                ItineraryKey.of(offer.slices()),
                shown.price(),
                shown.approximate(),
                offer.bookingType(),
                offer.bookingLink(),
                offer.slices());
    }

    private LocalDateTime departure() {
        return slices.getFirst().segments().getFirst().departure();
    }
}
