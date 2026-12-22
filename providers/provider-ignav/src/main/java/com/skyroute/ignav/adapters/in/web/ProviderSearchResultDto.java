package com.skyroute.ignav.adapters.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.skyroute.ignav.application.ProviderSearchResult;
import com.skyroute.ignav.domain.ProviderOffer;
import java.util.List;

/** C2 ProviderSearchResult as answered. Optional members that are absent are left out, never sent as null. */
public record ProviderSearchResultDto(String provider, boolean realCall, List<OfferDto> offers) {

    static final String IGNAV = "IGNAV";

    static ProviderSearchResultDto from(ProviderSearchResult result) {
        return new ProviderSearchResultDto(
                IGNAV,
                result.realCall(),
                result.offers().stream().map(OfferDto::from).toList());
    }

    /** C2 ProviderOffer. The booking link is asked for with the token. */
    public record OfferDto(
            String providerOfferId, MoneyDto price, String bookingType, String bookingToken, List<SliceDto> slices) {

        private static final String REDIRECT = "REDIRECT";

        static OfferDto from(ProviderOffer offer) {
            return new OfferDto(
                    offer.providerOfferId(),
                    new MoneyDto(offer.price().amountAsString(), offer.price().currency()),
                    REDIRECT,
                    offer.bookingToken().value(),
                    offer.slices().stream().map(SliceDto::from).toList());
        }

        /** Without the token. */
        @Override
        public String toString() {
            return "OfferDto[providerOfferId=" + providerOfferId + "]";
        }
    }

    /** C2 Money: the amount is a decimal string. */
    public record MoneyDto(String amount, String currency) {}

    /** Same Slice shape as C1. */
    public record SliceDto(
            String origin, String destination, int durationMinutes, int stops, List<SegmentDto> segments) {
        static SliceDto from(ProviderOffer.Slice slice) {
            return new SliceDto(
                    slice.origin(),
                    slice.destination(),
                    slice.durationMinutes(),
                    slice.stops(),
                    slice.segments().stream().map(SegmentDto::from).toList());
        }
    }

    /** Same Segment shape as C1; the times are local, without a zone. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SegmentDto(
            String carrier,
            String carrierName,
            String flightNumber,
            String origin,
            String destination,
            String departure,
            String arrival,
            String aircraft) {
        static SegmentDto from(ProviderOffer.Segment segment) {
            return new SegmentDto(
                    segment.carrier(),
                    segment.carrierName(),
                    segment.flightNumber(),
                    segment.origin(),
                    segment.destination(),
                    segment.departure().toString(),
                    segment.arrival().toString(),
                    segment.aircraft());
        }
    }
}
