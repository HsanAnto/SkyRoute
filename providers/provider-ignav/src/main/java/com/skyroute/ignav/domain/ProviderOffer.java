package com.skyroute.ignav.domain;

import java.util.List;

/**
 * One offer in the C2 ProviderOffer shape.
 *
 * @param providerOfferId this provider's offer ID; prefixed {@code stub_} while the stand-in answers
 * @param price the price, amount as a decimal string
 * @param bookingType always {@code REDIRECT} for Ignav
 * @param bookingLink the provider's booking link, optional
 * @param slices one slice per direction; one in phase 0 (one way)
 */
public record ProviderOffer(
        String providerOfferId, OfferPrice price, String bookingType, String bookingLink, List<OfferSlice> slices) {

    public static final String REDIRECT = "REDIRECT";

    public ProviderOffer {
        slices = List.copyOf(slices);
    }

    /**
     * C2 Money.
     *
     * @param amount decimal string with exactly 2 decimals
     * @param currency ISO 4217 code
     */
    public record OfferPrice(String amount, String currency) {}

    /** C1/C2 Slice. */
    public record OfferSlice(
            String origin, String destination, int durationMinutes, int stops, List<OfferSegment> segments) {

        public OfferSlice {
            segments = List.copyOf(segments);
        }
    }

    /** C1/C2 Segment. */
    public record OfferSegment(
            String carrier,
            String carrierName,
            String flightNumber,
            String origin,
            String destination,
            String departure,
            String arrival,
            String aircraft) {}
}
