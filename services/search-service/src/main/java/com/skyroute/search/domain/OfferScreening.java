package com.skyroute.search.domain;

import com.skyroute.search.domain.RawOffer.RawSegment;
import com.skyroute.search.domain.RawOffer.RawSlice;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Keeps the usable offers of a provider answer and leaves out the others with a reason (U2 BR3.3). Of the usable ones at
 * most the 200 cheapest stay, so that no provider can fill the memory (NFR16.3).
 */
public final class OfferScreening {

    static final int MAX_OFFERS = 200;

    private static final int MAX_SLICES = 2;

    private OfferScreening() {}

    /**
     * @param usable the usable offers that stay, in the order they came
     * @param leftOut how many were left out for each reason
     */
    public record Result(List<ProviderOffer> usable, Map<LeftOutReason, Integer> leftOut) {}

    public static Result screen(Provider provider, List<RawOffer> offers, ExchangeRates rates) {
        List<ProviderOffer> usable = new ArrayList<>();
        Map<LeftOutReason, Integer> leftOut = new EnumMap<>(LeftOutReason.class);
        Set<String> seenIds = new HashSet<>();
        for (RawOffer offer : offers) {
            try {
                usable.add(accept(provider, offer, rates, seenIds));
            } catch (InvalidOfferException e) {
                leftOut.merge(e.reason(), 1, Integer::sum);
            }
        }
        if (usable.size() > MAX_OFFERS) {
            leftOut.put(LeftOutReason.OVER_LIMIT, usable.size() - MAX_OFFERS);
        }
        return new Result(cheapest(usable, rates), leftOut);
    }

    /** Compared in one currency; between equal prices the ID decides, so the order of the answer does not matter. */
    private static List<ProviderOffer> cheapest(List<ProviderOffer> usable, ExchangeRates rates) {
        if (usable.size() <= MAX_OFFERS) {
            return List.copyOf(usable);
        }
        PriceConverter converter = new PriceConverter(rates);
        Set<String> kept = usable.stream()
                .sorted(Comparator.comparing((ProviderOffer offer) -> converter
                                .convert(offer.price(), Currency.USD)
                                .price()
                                .amount())
                        .thenComparing(ProviderOffer::providerOfferId))
                .limit(MAX_OFFERS)
                .map(ProviderOffer::providerOfferId)
                .collect(Collectors.toSet());
        return usable.stream()
                .filter(offer -> kept.contains(offer.providerOfferId()))
                .toList();
    }

    private static ProviderOffer accept(Provider provider, RawOffer raw, ExchangeRates rates, Set<String> seenIds) {
        if (raw == null) {
            throw new InvalidOfferException(LeftOutReason.UNREADABLE);
        }
        if (!OfferId.isValid(provider, raw.providerOfferId())) {
            throw new InvalidOfferException(LeftOutReason.OFFER_ID);
        }
        if (!seenIds.add(raw.providerOfferId())) {
            throw new InvalidOfferException(LeftOutReason.REPEATED_ID);
        }
        if (!rates.supports(raw.currency())) {
            throw new InvalidOfferException(LeftOutReason.CURRENCY);
        }
        return new ProviderOffer(
                raw.providerOfferId(),
                price(raw),
                BookingType.of(raw.bookingType()).orElse(null),
                BookingLink.of(raw.bookingLink()).orElse(null),
                BookingToken.of(raw.bookingToken()).orElse(null),
                slices(raw.slices()));
    }

    private static Money price(RawOffer raw) {
        try {
            return Money.of(raw.amount(), raw.currency());
        } catch (IllegalArgumentException e) {
            throw new InvalidOfferException(LeftOutReason.PRICE);
        }
    }

    private static List<Slice> slices(List<RawSlice> raw) {
        // The size is checked before the content, so that a very long list is not read for nothing.
        if (raw == null || raw.size() > MAX_SLICES) {
            throw new InvalidOfferException(LeftOutReason.SLICES);
        }
        return raw.stream().map(OfferScreening::slice).toList();
    }

    private static Slice slice(RawSlice raw) {
        if (raw == null || raw.durationMinutes() == null) {
            throw new InvalidOfferException(LeftOutReason.SLICES);
        }
        if (raw.segments() == null) {
            throw new InvalidOfferException(LeftOutReason.SEGMENTS);
        }
        return new Slice(
                raw.origin(),
                raw.destination(),
                raw.durationMinutes(),
                raw.segments().stream().map(OfferScreening::segment).toList());
    }

    private static Segment segment(RawSegment raw) {
        if (raw == null) {
            throw new InvalidOfferException(LeftOutReason.SEGMENTS);
        }
        return new Segment(
                raw.carrier(),
                raw.carrierName(),
                raw.flightNumber(),
                raw.origin(),
                raw.destination(),
                localTime(raw.departure()),
                localTime(raw.arrival()),
                raw.aircraft());
    }

    private static LocalDateTime localTime(String text) {
        if (text == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(text);
        } catch (DateTimeParseException e) {
            throw new InvalidOfferException(LeftOutReason.SEGMENTS);
        }
    }
}
