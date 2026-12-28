package com.skyroute.search.domain;

import com.skyroute.search.domain.RawOffer.RawSegment;
import com.skyroute.search.domain.RawOffer.RawSlice;
import java.util.Arrays;
import java.util.List;

/**
 * Offers as the traveler sees them, in USD, for the tests of grouping, score and tags. A flight is written as
 * {@code IB6586@2027-01-21T15:35}: its first two characters are the carrier.
 */
public final class ShownOffers {

    private static final PriceConverter CONVERTER = new PriceConverter(TestData.RATES);

    private ShownOffers() {}

    /** One direction that takes the given time. */
    public static RawSlice slice(int minutes, String... flights) {
        return new RawSlice(
                "BOG",
                "MAD",
                minutes,
                Arrays.stream(flights).map(ShownOffers::segment).toList());
    }

    public static Offer shown(Provider provider, String id, String amount, RawSlice... slices) {
        return shown(provider, id, amount, "USD", slices);
    }

    /** @param currency one other than USD makes the price approximate */
    public static Offer shown(Provider provider, String id, String amount, String currency, RawSlice... slices) {
        RawOffer raw =
                new RawOffer(id, amount, currency, "REDIRECT", "https://www.example.com/" + id, null, List.of(slices));
        ProviderOffer usable = OfferScreening.screen(provider, List.of(raw), TestData.RATES)
                .usable()
                .getFirst();
        String fingerprint =
                provider == Provider.SKYROUTE_AIR ? null : new SearchKey(provider, TestData.REQUEST).fingerprint();
        return Offer.show(usable, provider, fingerprint, Currency.USD, CONVERTER, true);
    }

    static RawSegment segment(String flight) {
        String[] parts = flight.split("@");
        return new RawSegment(
                parts[0].substring(0, 2), null, parts[0], "BOG", "MAD", parts[1], "2027-01-22T08:20", null);
    }

    static List<String> ids(List<Offer> offers) {
        return offers.stream().map(offer -> offer.offerId().providerOfferId()).toList();
    }
}
