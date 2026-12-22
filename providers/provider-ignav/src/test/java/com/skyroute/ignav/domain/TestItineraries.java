package com.skyroute.ignav.domain;

import com.skyroute.ignav.domain.Itinerary.Flight;
import com.skyroute.ignav.domain.Itinerary.Leg;
import java.math.BigDecimal;
import java.util.List;

/** The base data of the tests: BOG to MAD with Iberia, 1000 USD. Variations change one thing at a time. */
public final class TestItineraries {

    public static final Flight FLIGHT = new Flight(
            "IB",
            "Iberia",
            "6586",
            "BOG",
            "MAD",
            "2027-01-20T15:35:00",
            "2027-01-21T08:20:00",
            "2027-01-20T20:35:00Z",
            "2027-01-21T07:20:00Z",
            "A350");

    public static final Leg OUTBOUND = new Leg(645, List.of(FLIGHT));

    public static final Leg INBOUND = new Leg(
            660,
            List.of(new Flight(
                    "IB",
                    "Iberia",
                    "6585",
                    "MAD",
                    "BOG",
                    "2027-02-01T12:00:00",
                    "2027-02-01T17:00:00",
                    null,
                    null,
                    null)));

    private TestItineraries() {}

    public static Itinerary oneWay(String token, String amount) {
        return oneWay(token, amount, "USD");
    }

    public static Itinerary oneWay(String token, String amount, String currency) {
        return new Itinerary(token, "economy", new BigDecimal(amount), currency, OUTBOUND, null);
    }

    public static Itinerary withOutbound(Leg outbound) {
        return new Itinerary("token-1", "economy", new BigDecimal("1000"), "USD", outbound, null);
    }

    public static Itinerary withFlights(Flight... flights) {
        return withOutbound(new Leg(645, List.of(flights)));
    }

    public static Flight flight(String carrierCode, String flightNumber) {
        return new Flight(
                carrierCode,
                null,
                flightNumber,
                "BOG",
                "MAD",
                "2027-01-20T15:35:00",
                "2027-01-21T08:20:00",
                null,
                null,
                null);
    }

    public static Flight between(String origin, String destination, String departure, String arrival) {
        return new Flight("IB", null, "6586", origin, destination, departure, arrival, null, null, null);
    }

    /** An offer whose ID depends only on the flight number. */
    public static ProviderOffer offer(int flightNumber, String amount, String currency) {
        Itinerary itinerary = new Itinerary(
                "token-" + flightNumber + "-" + amount,
                "economy",
                new BigDecimal(amount),
                currency,
                new Leg(645, List.of(flight("IB", String.valueOf(flightNumber)))),
                null);
        return ItineraryMapper.map(itinerary, false).offer();
    }
}
