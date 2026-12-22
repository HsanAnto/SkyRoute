package com.skyroute.ignav.domain;

import com.skyroute.ignav.domain.Itinerary.Flight;
import com.skyroute.ignav.domain.Itinerary.Leg;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Turns an itinerary into an offer, or says why it cannot be used (BR3.1 to BR3.4). It never throws, so one bad
 * itinerary does not discard the others.
 */
public final class ItineraryMapper {

    private static final int MAX_FLIGHTS = 4;
    private static final int MAX_NAME_LENGTH = 60;
    private static final Pattern CARRIER = Pattern.compile("[A-Z0-9]{1,3}");
    private static final Pattern FLIGHT_NUMBER = Pattern.compile("[A-Z0-9]{2,8}");
    private static final Pattern AIRPORT = Pattern.compile("[A-Z]{3}");

    private ItineraryMapper() {}

    /** Exactly one of the two is {@code null}. */
    public record Mapped(ProviderOffer offer, LeftOutReason leftOut) {}

    /** Ends the mapping of one itinerary; used only inside this class. */
    private static final class LeftOut extends Exception {

        private final transient LeftOutReason reason;

        private LeftOut(LeftOutReason reason) {
            super(null, null, false, false);
            this.reason = reason;
        }
    }

    public static Mapped map(Itinerary itinerary, boolean roundTrip) {
        try {
            return new Mapped(offer(itinerary, roundTrip), null);
        } catch (LeftOut e) {
            return new Mapped(null, e.reason);
        }
    }

    private static ProviderOffer offer(Itinerary itinerary, boolean roundTrip) throws LeftOut {
        require(itinerary != null, LeftOutReason.UNREADABLE);
        require(BookingToken.isValid(itinerary.token()), LeftOutReason.TOKEN);
        BigDecimal amount = Money.price(itinerary.amount());
        require(amount != null, LeftOutReason.PRICE);
        require(Money.isCurrency(itinerary.currency()), LeftOutReason.CURRENCY);
        List<ProviderOffer.Slice> slices = new ArrayList<>(2);
        slices.add(slice(itinerary.outbound()));
        if (roundTrip) {
            require(itinerary.inbound() != null, LeftOutReason.NO_RETURN);
            slices.add(slice(itinerary.inbound()));
        }
        return new ProviderOffer(
                OfferFingerprint.of(itinerary.cabin(), slices),
                new Money(amount, itinerary.currency()),
                new BookingToken(itinerary.token()),
                slices);
    }

    private static ProviderOffer.Slice slice(Leg leg) throws LeftOut {
        require(leg != null && leg.flights() != null, LeftOutReason.SEGMENTS);
        List<Flight> flights = leg.flights();
        require(!flights.isEmpty() && flights.size() <= MAX_FLIGHTS, LeftOutReason.SEGMENTS);
        List<ProviderOffer.Segment> segments = new ArrayList<>(flights.size());
        for (Flight flight : flights) {
            segments.add(segment(flight));
        }
        return new ProviderOffer.Slice(durationMinutes(leg), segments);
    }

    private static ProviderOffer.Segment segment(Flight flight) throws LeftOut {
        require(flight != null, LeftOutReason.SEGMENT);
        require(matches(CARRIER, flight.carrierCode()), LeftOutReason.SEGMENT);
        LocalDateTime departure = localTime(flight.departureLocal());
        LocalDateTime arrival = localTime(flight.arrivalLocal());
        require(
                matches(AIRPORT, flight.origin())
                        && matches(AIRPORT, flight.destination())
                        && departure != null
                        && arrival != null,
                LeftOutReason.SEGMENT);
        return new ProviderOffer.Segment(
                flight.carrierCode(),
                name(flight.carrierName()),
                flightNumber(flight.carrierCode(), flight.flightNumber()),
                flight.origin(),
                flight.destination(),
                departure,
                arrival,
                name(flight.aircraft()));
    }

    /** The carrier code once and then the digits as received, also when Ignav already puts the code first. */
    private static String flightNumber(String carrier, String number) throws LeftOut {
        require(number != null && !number.isEmpty(), LeftOutReason.SEGMENT);
        String whole = number.startsWith(carrier) ? number : carrier + number;
        require(whole.length() > carrier.length() && matches(FLIGHT_NUMBER, whole), LeftOutReason.SEGMENT);
        return whole;
    }

    /** The difference of two local times is wrong across time zones, so only UTC times can replace a duration. */
    private static int durationMinutes(Leg leg) throws LeftOut {
        if (leg.durationMinutes() != null && leg.durationMinutes() > 0) {
            return leg.durationMinutes();
        }
        Instant departure = utcTime(leg.flights().getFirst().departureUtc());
        Instant arrival = utcTime(leg.flights().getLast().arrivalUtc());
        require(departure != null && arrival != null && arrival.isAfter(departure), LeftOutReason.DURATION);
        long minutes = Duration.between(departure, arrival).toMinutes();
        require(minutes > 0 && minutes <= Integer.MAX_VALUE, LeftOutReason.DURATION);
        return (int) minutes;
    }

    private static LocalDateTime localTime(String text) {
        if (text == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(text).truncatedTo(ChronoUnit.MINUTES);
        } catch (DateTimeException e) {
            return null;
        }
    }

    /** Ignav does not say whether its UTC times end in {@code Z}, so both forms are read. */
    private static Instant utcTime(String text) {
        if (text == null) {
            return null;
        }
        try {
            return OffsetDateTime.parse(text).toInstant();
        } catch (DateTimeException e) {
            LocalDateTime withoutZone = localTime(text);
            return withoutZone == null ? null : withoutZone.toInstant(ZoneOffset.UTC);
        }
    }

    private static String name(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        if (text.length() <= MAX_NAME_LENGTH) {
            return text;
        }
        boolean halfCharacter = Character.isHighSurrogate(text.charAt(MAX_NAME_LENGTH - 1));
        return text.substring(0, halfCharacter ? MAX_NAME_LENGTH - 1 : MAX_NAME_LENGTH);
    }

    private static boolean matches(Pattern pattern, String text) {
        return text != null && pattern.matcher(text).matches();
    }

    private static void require(boolean usable, LeftOutReason otherwise) throws LeftOut {
        if (!usable) {
            throw new LeftOut(otherwise);
        }
    }
}
