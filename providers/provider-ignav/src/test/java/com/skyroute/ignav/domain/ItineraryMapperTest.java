package com.skyroute.ignav.domain;

import static com.skyroute.ignav.domain.TestItineraries.FLIGHT;
import static com.skyroute.ignav.domain.TestItineraries.INBOUND;
import static com.skyroute.ignav.domain.TestItineraries.OUTBOUND;
import static com.skyroute.ignav.domain.TestItineraries.between;
import static com.skyroute.ignav.domain.TestItineraries.flight;
import static com.skyroute.ignav.domain.TestItineraries.oneWay;
import static com.skyroute.ignav.domain.TestItineraries.withFlights;
import static com.skyroute.ignav.domain.TestItineraries.withOutbound;
import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.ignav.domain.Itinerary.Flight;
import com.skyroute.ignav.domain.Itinerary.Leg;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** BR3.1 to BR3.3: an itinerary becomes an offer, or is left out with a reason; nothing is guessed. */
class ItineraryMapperTest {

    @Test
    void aOneWayTripBecomesOneSliceWithTheFlightsOfTheMarketingCarrier() {
        ProviderOffer offer = usable(oneWay("token-1", "1000"));

        assertThat(offer.bookingToken().value()).isEqualTo("token-1");
        assertThat(offer.price().currency()).isEqualTo("USD");
        assertThat(offer.slices()).hasSize(1);
        ProviderOffer.Slice slice = offer.slices().getFirst();
        assertThat(slice.origin()).isEqualTo("BOG");
        assertThat(slice.destination()).isEqualTo("MAD");
        assertThat(slice.durationMinutes()).isEqualTo(645);
        assertThat(slice.stops()).isZero();
        assertThat(slice.segments())
                .containsExactly(new ProviderOffer.Segment(
                        "IB",
                        "Iberia",
                        "IB6586",
                        "BOG",
                        "MAD",
                        LocalDateTime.of(2027, 1, 20, 15, 35),
                        LocalDateTime.of(2027, 1, 21, 8, 20),
                        "A350"));
    }

    @Test
    void aRoundTripHasTheOutboundSliceFirst() {
        Itinerary itinerary = new Itinerary("token-1", "economy", new BigDecimal("1000"), "USD", OUTBOUND, INBOUND);

        assertThat(ItineraryMapper.map(itinerary, true).offer().slices())
                .extracting(ProviderOffer.Slice::origin)
                .containsExactly("BOG", "MAD");
    }

    @Test
    void aSliceGoesFromTheFirstAirportToTheLastAndCountsTheStops() {
        ProviderOffer.Slice slice = usable(withFlights(
                        between("BOG", "MIA", "2027-01-20T08:00:00", "2027-01-20T12:00:00"),
                        between("MIA", "LIS", "2027-01-20T18:00:00", "2027-01-21T07:00:00"),
                        between("LIS", "MAD", "2027-01-21T09:00:00", "2027-01-21T11:20:00")))
                .slices()
                .getFirst();

        assertThat(slice.origin()).isEqualTo("BOG");
        assertThat(slice.destination()).isEqualTo("MAD");
        assertThat(slice.stops()).isEqualTo(2);
    }

    @ParameterizedTest
    @CsvSource({"AV, 26, AV26", "AV, 0101, AV0101", "AV, AV0101, AV0101", "3U, 3U8881, 3U8881", "U2, 2123, U22123"})
    void theFlightNumberHasTheCarrierCodeOnce(String carrier, String number, String shown) {
        assertThat(firstSegment(withFlights(flight(carrier, number))).flightNumber())
                .isEqualTo(shown);
    }

    @ParameterizedTest
    @CsvSource({
        "1000,                1000.00",
        "1000.1,              1000.10",
        "1000.125,            1000.12",
        "1000.135,            1000.14",
        "1e3,                 1000.00",
        "329.99999999999994,  330.00",
        "123456789012.34,     123456789012.34",
        "0.01,                0.01"
    })
    void thePriceKeepsItsDigitsAndIsRoundedHalfEvenToTwoDecimals(String amount, String shown) {
        assertThat(usable(oneWay("token-1", amount)).price().amountAsString()).isEqualTo(shown);
    }

    @ParameterizedTest
    @CsvSource({
        "2027-01-20T20:35:00Z,      2027-01-21T07:20:00Z",
        "2027-01-20T20:35:00,       2027-01-21T07:20:00",
        "2027-01-20T15:35:00-05:00, 2027-01-21T08:20:00+01:00"
    })
    void aMissingDurationIsWorkedOutFromTheUtcTimes(String departure, String arrival) {
        Flight first = withUtc(FLIGHT, departure, null);
        Flight last = withUtc(FLIGHT, null, arrival);

        assertThat(usable(withOutbound(new Leg(null, List.of(first, last))))
                        .slices()
                        .getFirst()
                        .durationMinutes())
                .isEqualTo(645);
    }

    @Test
    void namesAreCutAtSixtyCharactersAndEmptyOnesAreAbsent() {
        String longName = "Ñ".repeat(61);
        ProviderOffer.Segment cut = firstSegment(withFlights(named(longName, longName)));
        ProviderOffer.Segment empty = firstSegment(withFlights(named(" ", "")));

        assertThat(cut.carrierName()).isEqualTo("Ñ".repeat(60));
        assertThat(cut.aircraft()).hasSize(60);
        assertThat(empty.carrierName()).isNull();
        assertThat(empty.aircraft()).isNull();
    }

    @Test
    void anArrivalThatReadsEarlierThanItsDepartureIsAccepted() {
        assertThat(usable(withFlights(between("AKL", "LAX", "2027-01-20T20:00:00", "2027-01-20T12:00:00"))))
                .isNotNull();
    }

    @ParameterizedTest
    @MethodSource("unusable")
    void anUnusableItineraryIsLeftOutWithItsReason(Itinerary itinerary, LeftOutReason reason) {
        ItineraryMapper.Mapped mapped = ItineraryMapper.map(itinerary, false);

        assertThat(mapped.offer()).isNull();
        assertThat(mapped.leftOut()).isEqualTo(reason);
    }

    static Stream<Arguments> unusable() {
        return Stream.of(
                Arguments.of(null, LeftOutReason.UNREADABLE),
                Arguments.of(oneWay(null, "1"), LeftOutReason.TOKEN),
                Arguments.of(oneWay("", "1"), LeftOutReason.TOKEN),
                Arguments.of(oneWay("t".repeat(2049), "1"), LeftOutReason.TOKEN),
                Arguments.of(oneWay("token\n", "1"), LeftOutReason.TOKEN),
                Arguments.of(oneWay("tokén", "1"), LeftOutReason.TOKEN),
                Arguments.of(withAmount(null), LeftOutReason.PRICE),
                Arguments.of(oneWay("t", "0"), LeftOutReason.PRICE),
                Arguments.of(oneWay("t", "-5"), LeftOutReason.PRICE),
                Arguments.of(oneWay("t", "0.004"), LeftOutReason.PRICE),
                Arguments.of(oneWay("t", "1e999999999"), LeftOutReason.PRICE),
                Arguments.of(oneWay("t", "1e-999999999"), LeftOutReason.PRICE),
                Arguments.of(oneWay("t", "1", null), LeftOutReason.CURRENCY),
                Arguments.of(oneWay("t", "1", "usd"), LeftOutReason.CURRENCY),
                Arguments.of(withOutbound(null), LeftOutReason.SEGMENTS),
                Arguments.of(withOutbound(new Leg(1, null)), LeftOutReason.SEGMENTS),
                Arguments.of(withFlights(), LeftOutReason.SEGMENTS),
                Arguments.of(withFlights(FLIGHT, FLIGHT, FLIGHT, FLIGHT, FLIGHT), LeftOutReason.SEGMENTS),
                Arguments.of(withOutbound(new Leg(1, Collections.singletonList(null))), LeftOutReason.SEGMENT),
                Arguments.of(withFlights(flight(null, "1")), LeftOutReason.SEGMENT),
                Arguments.of(withFlights(flight("IBER", "1")), LeftOutReason.SEGMENT),
                Arguments.of(withFlights(flight("IB", null)), LeftOutReason.SEGMENT),
                Arguments.of(withFlights(flight("IB", "IB")), LeftOutReason.SEGMENT),
                Arguments.of(withFlights(flight("IB", "1234567")), LeftOutReason.SEGMENT),
                Arguments.of(withFlights(between(null, "MAD", TIME, TIME)), LeftOutReason.SEGMENT),
                Arguments.of(withFlights(between("BOG", "MADR", TIME, TIME)), LeftOutReason.SEGMENT),
                Arguments.of(withFlights(between("BOG", "MAD", null, TIME)), LeftOutReason.SEGMENT),
                Arguments.of(withFlights(between("BOG", "MAD", TIME, TIME + "Z")), LeftOutReason.SEGMENT),
                Arguments.of(withOutbound(new Leg(null, List.of(flight("IB", "1")))), LeftOutReason.DURATION),
                Arguments.of(
                        withOutbound(new Leg(
                                null, List.of(withUtc(FLIGHT, "2027-01-21T07:20:00Z", "2027-01-20T20:35:00Z")))),
                        LeftOutReason.DURATION));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void onlyARoundTripNeedsAnInboundLeg(boolean roundTrip) {
        ItineraryMapper.Mapped mapped = ItineraryMapper.map(oneWay("t", "1"), roundTrip);

        assertThat(mapped.leftOut()).isEqualTo(roundTrip ? LeftOutReason.NO_RETURN : null);
    }

    @Test
    void theLimitsThemselvesAreAccepted() {
        assertThat(usable(oneWay("t".repeat(2048), "1"))).isNotNull();
        assertThat(usable(withFlights(FLIGHT, FLIGHT, FLIGHT, FLIGHT))).isNotNull();
        assertThat(firstSegment(withFlights(flight("IB", "123456"))).flightNumber())
                .hasSize(8);
    }

    @Test
    void theTokenIsInNoTextForm() {
        Itinerary itinerary = oneWay("marker-token", "1");

        assertThat(itinerary.toString()).doesNotContain("marker-token");
        assertThat(usable(itinerary).toString()).doesNotContain("marker-token");
    }

    private static final String TIME = "2027-01-20T15:35:00";

    private static ProviderOffer usable(Itinerary itinerary) {
        ItineraryMapper.Mapped mapped = ItineraryMapper.map(itinerary, false);
        assertThat(mapped.leftOut()).isNull();
        return mapped.offer();
    }

    private static ProviderOffer.Segment firstSegment(Itinerary itinerary) {
        return usable(itinerary).slices().getFirst().segments().getFirst();
    }

    private static Itinerary withAmount(BigDecimal amount) {
        return new Itinerary("t", "economy", amount, "USD", OUTBOUND, null);
    }

    private static Flight withUtc(Flight flight, String departureUtc, String arrivalUtc) {
        return new Flight(
                flight.carrierCode(),
                flight.carrierName(),
                flight.flightNumber(),
                flight.origin(),
                flight.destination(),
                flight.departureLocal(),
                flight.arrivalLocal(),
                departureUtc,
                arrivalUtc,
                flight.aircraft());
    }

    private static Flight named(String carrierName, String aircraft) {
        return new Flight("IB", carrierName, "1", "BOG", "MAD", TIME, TIME, null, null, aircraft);
    }
}
