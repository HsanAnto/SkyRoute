package com.skyroute.search.adapters.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.skyroute.search.domain.Money;
import com.skyroute.search.domain.ProviderStatus;
import com.skyroute.search.domain.Segment;
import com.skyroute.search.domain.Slice;
import com.skyroute.search.domain.StubOffer;
import com.skyroute.search.domain.StubSearchResult;
import java.util.List;

/** C1 SearchResult as answered on {@code POST /api/v1/searches}. Money amounts are decimal strings. */
public record SearchResultDto(
        String searchId, String status, List<ProviderStatusDto> providers, List<OfferDto> offers) {

    static SearchResultDto from(StubSearchResult result) {
        return new SearchResultDto(
                result.searchId(),
                result.status().name(),
                result.providers().stream().map(ProviderStatusDto::from).toList(),
                result.offers().stream().map(OfferDto::from).toList());
    }

    /** C1 ProviderStatus. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ProviderStatusDto(String provider, String status, int offers, Long latencyMs) {
        static ProviderStatusDto from(ProviderStatus status) {
            return new ProviderStatusDto(
                    status.provider(), status.status().name(), status.offers(), status.latencyMs());
        }
    }

    /** C1 Offer, reduced to what the stub fills. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record OfferDto(
            String offerId,
            String provider,
            String itineraryKey,
            MoneyDto price,
            String bookingType,
            String bookingLink,
            List<SliceDto> slices) {
        static OfferDto from(StubOffer offer) {
            return new OfferDto(
                    offer.offerId(),
                    offer.provider(),
                    offer.itineraryKey(),
                    MoneyDto.from(offer.price()),
                    offer.bookingType(),
                    offer.bookingLink(),
                    offer.slices().stream().map(SliceDto::from).toList());
        }
    }

    /** C1 Money: the amount is a decimal string. */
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

    /** C1 Segment. */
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
                    segment.departure(),
                    segment.arrival(),
                    segment.aircraft());
        }
    }
}
