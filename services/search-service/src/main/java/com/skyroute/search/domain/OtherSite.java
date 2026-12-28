package com.skyroute.search.domain;

/**
 * The same flight at another provider than the one of the card, with what is needed to book there (BR4.3).
 *
 * @param provider never the provider of the card
 * @param offerId this provider's own offer, for its details and its booking link
 * @param price in the requested currency, not lower than the price of the card
 * @param approximatePrice true only when the price was converted
 * @param bookingLink the provider's booking page, or {@code null}
 * @param bookingLinkOnRequest true when there is no link and it can be asked for
 */
public record OtherSite(
        Provider provider,
        OfferId offerId,
        Money price,
        boolean approximatePrice,
        BookingLink bookingLink,
        boolean bookingLinkOnRequest) {

    static OtherSite of(Offer offer) {
        return new OtherSite(
                offer.provider(),
                offer.offerId(),
                offer.price(),
                offer.approximatePrice(),
                offer.bookingLink(),
                offer.bookingLinkOnRequest());
    }
}
