package com.skyroute.ignav.adapters.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.skyroute.ignav.application.ProviderSearchResult;
import com.skyroute.ignav.domain.ProviderOffer;
import java.util.List;

/** C2 ProviderSearchResult as answered. Optional members that are absent are left out, never sent as null. */
public record ProviderSearchResultDto(String provider, boolean realCall, List<OfferDto> offers) {

    static ProviderSearchResultDto from(ProviderSearchResult result) {
        return new ProviderSearchResultDto(
                result.provider(),
                result.realCall(),
                result.offers().stream().map(OfferDto::from).toList());
    }

    /** C2 ProviderOffer. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record OfferDto(
            String providerOfferId, MoneyDto price, String bookingType, String bookingLink, List<SliceDto> slices) {
        static OfferDto from(ProviderOffer offer) {
            return new OfferDto(
                    offer.providerOfferId(),
                    new MoneyDto(offer.price().amount(), offer.price().currency()),
                    offer.bookingType(),
                    offer.bookingLink(),
                    offer.slices().stream().map(SliceDto::from).toList());
        }
    }

    /** C2 Money: the amount is a decimal string. */
    public record MoneyDto(String amount, String currency) {}

    /** Same Slice shape as C1. */
    public record SliceDto(
            String origin, String destination, int durationMinutes, int stops, List<SegmentDto> segments) {
        static SliceDto from(ProviderOffer.OfferSlice slice) {
            return new SliceDto(
                    slice.origin(),
                    slice.destination(),
                    slice.durationMinutes(),
                    slice.stops(),
                    slice.segments().stream().map(SegmentDto::from).toList());
        }
    }

    /** Same Segment shape as C1. */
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
        static SegmentDto from(ProviderOffer.OfferSegment segment) {
            return new SegmentDto(
                    segment.carrier(),
                    segment.carrierName(),
                    segment.flightNumber(),
                    segment.origin(),
                    segment.destination(),
                    segment.departure(),
                    segment.arrival(),
                    segment.aircraft());
        }
    }
}
