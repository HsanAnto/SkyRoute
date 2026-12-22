package com.skyroute.search.domain;

import java.util.List;
import java.util.regex.Pattern;

/**
 * A usable offer in the provider's own currency, before pricing for the traveler (C2).
 *
 * @param providerOfferId the provider's ID, 1 to 256 printable ASCII characters
 * @param price total for all passengers and all slices, greater than 0
 * @param bookingType where it is booked
 * @param bookingLink the provider's booking page, or {@code null}
 * @param slices one or two directions
 */
public record ProviderOffer(
        String providerOfferId, Money price, BookingType bookingType, BookingLink bookingLink, List<Slice> slices) {

    private static final int MAX_SLICES = 2;
    private static final Pattern ID = Pattern.compile("^[\\x20-\\x7E]{1,256}$");

    public ProviderOffer {
        if (!isValidId(providerOfferId)) {
            throw new InvalidOfferException(LeftOutReason.OFFER_ID);
        }
        if (price == null || price.amount().signum() <= 0) {
            throw new InvalidOfferException(LeftOutReason.PRICE);
        }
        if (bookingType == null) {
            throw new InvalidOfferException(LeftOutReason.BOOKING_TYPE);
        }
        if (slices == null || slices.isEmpty() || slices.size() > MAX_SLICES) {
            throw new InvalidOfferException(LeftOutReason.SLICES);
        }
        slices = List.copyOf(slices);
    }

    static boolean isValidId(String id) {
        return id != null && ID.matcher(id).matches() && !id.isBlank();
    }
}
