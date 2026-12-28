package com.skyroute.search.domain;

import java.time.LocalDateTime;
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
 * @param bookingLinkOnRequest true when there is no link and it can be asked for
 * @param slices one or two directions
 * @param alsoAvailableAt the same flights at other providers; empty when no other one sells them
 */
public record Offer(
        OfferId offerId,
        Provider provider,
        String itineraryKey,
        Money price,
        boolean approximatePrice,
        BookingType bookingType,
        BookingLink bookingLink,
        boolean bookingLinkOnRequest,
        List<Slice> slices,
        List<OtherSite> alsoAvailableAt) {

    public Offer {
        slices = List.copyOf(slices);
        alsoAvailableAt = List.copyOf(alsoAvailableAt);
    }

    /**
     * Prices a provider's offer in the requested currency and gives it its public identity.
     *
     * @param searchFingerprint the search it belongs to; {@code null} for a provider that is never stored
     * @param stored whether its search is stored; without it nobody can ask for the link later (BR5.1)
     */
    public static Offer show(
            ProviderOffer offer,
            Provider provider,
            String searchFingerprint,
            Currency currency,
            PriceConverter converter,
            boolean stored) {
        PriceConverter.ShownPrice shown = converter.convert(offer.price(), currency);
        return new Offer(
                new OfferId(provider, offer.providerOfferId(), searchFingerprint),
                provider,
                ItineraryKey.of(offer.slices()),
                shown.price(),
                shown.approximate(),
                offer.bookingType(),
                offer.bookingLink(),
                stored && offer.linkOnRequest(),
                offer.slices(),
                List.of());
    }

    Offer alsoAvailableAt(List<OtherSite> others) {
        return new Offer(
                offerId,
                provider,
                itineraryKey,
                price,
                approximatePrice,
                bookingType,
                bookingLink,
                bookingLinkOnRequest,
                slices,
                others);
    }

    /** Over all slices. */
    int totalMinutes() {
        return slices.stream().mapToInt(Slice::durationMinutes).sum();
    }

    /** Over all slices. */
    int totalStops() {
        return slices.stream().mapToInt(Slice::stops).sum();
    }

    /** Local time of the first departure. */
    LocalDateTime departure() {
        return slices.getFirst().segments().getFirst().departure();
    }
}
