package com.skyroute.search.domain;

import com.skyroute.search.domain.RawOffer.RawSegment;
import com.skyroute.search.domain.RawOffer.RawSlice;
import java.math.BigDecimal;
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

    private TestData() {}

    public static RawOffer rawOffer(String id, String amount, String currency) {
        return new RawOffer(id, amount, currency, "REDIRECT", "https://www.example.com/book/1", List.of(SLICE));
    }

    /** A usable offer as it would come out of the screening. */
    public static ProviderOffer offer(String id, String amount, String currency) {
        return OfferScreening.screen(List.of(rawOffer(id, amount, currency)), RATES)
                .usable()
                .getFirst();
    }

    public static ProviderOffer offerDeparting(String id, String amount, String departure) {
        RawSegment segment = new RawSegment("IB", null, "IB6586", "BOG", "MAD", departure, "2027-01-22T08:20", null);
        RawOffer raw = new RawOffer(
                id, amount, "USD", "REDIRECT", null, List.of(new RawSlice("BOG", "MAD", 645, List.of(segment))));
        return OfferScreening.screen(List.of(raw), RATES).usable().getFirst();
    }
}
