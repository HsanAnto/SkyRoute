package com.skyroute.ignav.domain;

import static com.skyroute.ignav.domain.TestItineraries.INBOUND;
import static com.skyroute.ignav.domain.TestItineraries.OUTBOUND;
import static com.skyroute.ignav.domain.TestItineraries.between;
import static com.skyroute.ignav.domain.TestItineraries.flight;
import static com.skyroute.ignav.domain.TestItineraries.oneWay;
import static com.skyroute.ignav.domain.TestItineraries.withFlights;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** BR3.4: the ID of an offer comes from its flights, so the same flights have the same ID in every search. */
class OfferFingerprintTest {

    private static final String BASE = id(oneWay("token-1", "1000"));

    @Test
    void theIdIsShortPrintableAsciiAndDoesNotDependOnTheTokenOrThePrice() {
        assertThat(BASE).matches("[0-9a-f]{64}");
        assertThat(id(oneWay("another-token", "1.50", "EUR"))).isEqualTo(BASE);
    }

    @Test
    void theIdChangesWithEveryPartOfAFlight() {
        String departure = "2027-01-20T15:35:00";
        String arrival = "2027-01-21T08:20:00";
        String base = id(withFlights(between("BOG", "MAD", departure, arrival)));

        assertThat(base).isEqualTo(BASE);
        assertThat(id(withFlights(flight("AV", "6586")))).isNotEqualTo(base);
        assertThat(id(withFlights(flight("IB", "6587")))).isNotEqualTo(base);
        assertThat(id(withFlights(between("MDE", "MAD", departure, arrival)))).isNotEqualTo(base);
        assertThat(id(withFlights(between("BOG", "BCN", departure, arrival)))).isNotEqualTo(base);
        assertThat(id(withFlights(between("BOG", "MAD", "2027-01-20T15:36:00", arrival))))
                .isNotEqualTo(base);
    }

    @Test
    void theIdDependsOnTheCabinAndTheDirections() {
        Itinerary business = new Itinerary("t", "business", new BigDecimal("1"), "USD", OUTBOUND, null);
        Itinerary roundTrip = new Itinerary("t", "economy", new BigDecimal("1"), "USD", OUTBOUND, INBOUND);

        assertThat(id(business)).isNotEqualTo(BASE);
        assertThat(ItineraryMapper.map(roundTrip, true).offer().providerOfferId())
                .isNotEqualTo(BASE);
    }

    @Test
    void twoFlightsInOneDirectionAreNotTwoDirections() {
        Itinerary connection =
                withFlights(TestItineraries.FLIGHT, INBOUND.flights().getFirst());
        Itinerary roundTrip = new Itinerary("t", "economy", new BigDecimal("1"), "USD", OUTBOUND, INBOUND);

        assertThat(id(connection))
                .isNotEqualTo(ItineraryMapper.map(roundTrip, true).offer().providerOfferId());
    }

    private static String id(Itinerary itinerary) {
        return ItineraryMapper.map(itinerary, false).offer().providerOfferId();
    }
}
