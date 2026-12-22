package com.skyroute.search.adapters.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.skyroute.search.domain.Money;
import com.skyroute.search.domain.Offer;
import com.skyroute.search.domain.Segment;
import com.skyroute.search.domain.Slice;
import java.util.List;

/** C1 Offer. Money amounts are decimal strings; optional values that are not known are absent. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OfferDto(
        String offerId,
        String provider,
        String itineraryKey,
        MoneyDto price,
        boolean approximatePrice,
        String bookingType,
        String bookingLink,
        Boolean bookingLinkOnRequest,
        List<SliceDto> slices) {

    static OfferDto from(Offer offer) {
        return new OfferDto(
                offer.offerId().text(),
                offer.provider().name(),
                offer.itineraryKey(),
                MoneyDto.from(offer.price()),
                offer.approximatePrice(),
                offer.bookingType().name(),
                offer.bookingLink() == null ? null : offer.bookingLink().value(),
                offer.bookingLinkOnRequest() ? Boolean.TRUE : null,
                offer.slices().stream().map(SliceDto::from).toList());
    }

    /** C1 Money. */
    public record MoneyDto(String amount, String currency) {
        static MoneyDto from(Money money) {
            return new MoneyDto(money.amountAsString(), money.currency());
        }
    }

    /** C1 Slice. */
    public record SliceDto(
            String origin, String destination, int durationMinutes, int stops, List<SegmentDto> segments) {
        static SliceDto from(Slice slice) {
            return new SliceDto(
                    slice.origin(),
                    slice.destination(),
                    slice.durationMinutes(),
                    slice.stops(),
                    slice.segments().stream().map(SegmentDto::from).toList());
        }
    }

    /** C1 Segment. Times are local times of the airport, without offset. */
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
        static SegmentDto from(Segment segment) {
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
