package com.skyroute.search.domain;

import java.util.List;
import java.util.stream.Collectors;

/**
 * One offer of the stub search, in the C1 Offer shape reduced to what S0 shows (entities.md).
 *
 * @param offerId opaque offer ID; in phase 0 the provider offer ID, which always starts with {@code stub_}
 * @param provider always {@code IGNAV} in phase 0
 * @param itineraryKey fingerprint of carrier, flight number and departure of every segment (FR5.1)
 * @param price the price
 * @param bookingType always {@code REDIRECT} for Ignav
 * @param bookingLink the provider booking link, optional
 * @param slices exactly one slice (one way)
 */
public record StubOffer(
        String offerId,
        String provider,
        String itineraryKey,
        Money price,
        String bookingType,
        String bookingLink,
        List<Slice> slices) {

    public static final String STUB_PREFIX = "stub_";
    public static final String REDIRECT = "REDIRECT";

    public StubOffer {
        if (offerId == null || !offerId.startsWith(STUB_PREFIX)) {
            throw new IllegalArgumentException("a stub offer ID must start with " + STUB_PREFIX);
        }
        if (price == null) {
            throw new IllegalArgumentException("price is required");
        }
        if (slices == null || slices.size() != 1) {
            throw new IllegalArgumentException("a stub offer has exactly one slice");
        }
        slices = List.copyOf(slices);
    }

    /** Builds an IGNAV redirect offer from what the adapter answered; the offer ID keeps the provider's ID. */
    public static StubOffer fromProvider(String providerOfferId, Money price, String bookingLink, Slice slice) {
        return new StubOffer(
                providerOfferId,
                ProviderStatus.IGNAV,
                itineraryKeyOf(slice),
                price,
                REDIRECT,
                bookingLink,
                List.of(slice));
    }

    private static String itineraryKeyOf(Slice slice) {
        return slice.segments().stream()
                .map(segment -> segment.flightNumber() + "@" + segment.departure())
                .collect(Collectors.joining("|"));
    }
}
