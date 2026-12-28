package com.skyroute.search.domain;

import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Names the same flights across providers: carrier, flight number and departure to the minute of every segment, in
 * order (BR4.1). Carrier and number are the ones the ticket is sold under.
 */
final class ItineraryKey {

    /** Two capital letters or digits, at least one of them a letter. */
    private static final Pattern CARRIER = Pattern.compile("^(?![0-9]{2})[A-Z0-9]{2}$");

    private static final Pattern NUMBER = Pattern.compile("^[0-9]+$");
    private static final Pattern ZEROS_AT_THE_START = Pattern.compile("^0+(?=[0-9])");
    private static final int CARRIER_LENGTH = 2;

    private ItineraryKey() {}

    /** Whether every carrier and flight number has the form of C2, so that the key can be compared with others. */
    static boolean comparable(List<Slice> slices) {
        return segments(slices).allMatch(ItineraryKey::usual);
    }

    static String of(List<Slice> slices) {
        return Fingerprint.of(segments(slices)
                .flatMap(segment -> Stream.of(
                        segment.carrier(),
                        usual(segment)
                                ? ZEROS_AT_THE_START.matcher(number(segment)).replaceFirst("")
                                : segment.flightNumber(),
                        segment.departure().truncatedTo(ChronoUnit.MINUTES).toString()))
                .toList());
    }

    private static Stream<Segment> segments(List<Slice> slices) {
        return slices.stream().flatMap(slice -> slice.segments().stream());
    }

    private static boolean usual(Segment segment) {
        return CARRIER.matcher(segment.carrier()).matches()
                && segment.flightNumber().startsWith(segment.carrier())
                && NUMBER.matcher(number(segment)).matches();
    }

    private static String number(Segment segment) {
        return segment.flightNumber().substring(CARRIER_LENGTH);
    }
}
