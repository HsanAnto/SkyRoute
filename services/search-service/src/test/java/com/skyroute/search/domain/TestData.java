package com.skyroute.search.domain;

import com.skyroute.search.domain.RawOffer.RawSegment;
import com.skyroute.search.domain.RawOffer.RawSlice;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** The base data of the tests: BOG to MAD, 1 adult, ECONOMY, USD; 1 USD = 0.90 EUR = 4000 COP. */
public final class TestData {

    public static final ExchangeRates RATES = new ExchangeRates(
            "2026-12-21",
            Map.of(
                    Currency.USD, new BigDecimal("1"),
                    Currency.EUR, new BigDecimal("0.90"),
                    Currency.COP, new BigDecimal("4000")));

    public static final SearchRequest REQUEST = new SearchRequest(
            "BOG", "MAD", LocalDate.of(2027, 1, 21), null, new Passengers(1, 0, 0), Cabin.ECONOMY, Currency.USD);

    public static final RawSegment SEGMENT =
            new RawSegment("IB", "Iberia", "IB6586", "BOG", "MAD", "2027-01-21T15:35", "2027-01-22T08:20", "A350");

    public static final RawSlice SLICE = new RawSlice("BOG", "MAD", 645, List.of(SEGMENT));

    public static final String STORING_ID = "0b9f3c52-6d1e-4f7a-9c41-2f8f2f9f7a10";

    private TestData() {}

    public static RawOffer rawOffer(String id, String amount, String currency) {
        return new RawOffer(id, amount, currency, "REDIRECT", "https://www.example.com/book/1", null, List.of(SLICE));
    }

    /** An offer as Ignav sends it: a token to ask for the link with, and no link. */
    public static RawOffer rawOfferWithToken(String id, String amount, String token) {
        return new RawOffer(id, amount, "USD", "REDIRECT", null, token, List.of(SLICE));
    }

    /** A usable offer as it would come out of the screening. */
    public static ProviderOffer offer(String id, String amount, String currency) {
        return usable(rawOffer(id, amount, currency));
    }

    public static ProviderOffer offerWithToken(String id, String amount, String token) {
        return usable(rawOfferWithToken(id, amount, token));
    }

    public static ProviderOffer roundTripWithToken(String id, String amount, String token) {
        RawSegment back =
                new RawSegment("IB", null, "IB6585", "MAD", "BOG", "2027-01-28T12:00", "2027-01-28T17:00", null);
        RawSlice inbound = new RawSlice("MAD", "BOG", 660, List.of(back));
        return usable(new RawOffer(id, amount, "USD", "REDIRECT", null, token, List.of(SLICE, inbound)));
    }

    public static ProviderOffer offerDeparting(String id, String amount, String departure) {
        RawSegment segment = new RawSegment("IB", null, "IB6586", "BOG", "MAD", departure, "2027-01-22T08:20", null);
        return usable(new RawOffer(
                id, amount, "USD", "REDIRECT", null, null, List.of(new RawSlice("BOG", "MAD", 645, List.of(segment)))));
    }

    /** A search of 1 adult stored until the given time. */
    public static StoredResult stored(Instant expiresAt, ProviderOffer... offers) {
        return new StoredResult(STORING_ID, expiresAt, new Passengers(1, 0, 0), List.of(offers));
    }

    private static ProviderOffer usable(RawOffer raw) {
        return OfferScreening.screen(Provider.IGNAV, List.of(raw), RATES)
                .usable()
                .getFirst();
    }
}
