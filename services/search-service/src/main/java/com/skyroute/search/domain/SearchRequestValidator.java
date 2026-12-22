package com.skyroute.search.domain;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/** Turns input into a {@link SearchRequest}, or reports every broken rule at once (BR2.1 to BR2.6). */
public class SearchRequestValidator {

    static final int MAX_DAYS_AHEAD = 330;

    private static final ZoneOffset LAST_ZONE_ON_EARTH = ZoneOffset.ofHours(-12);
    private static final Pattern AIRPORT_CODE = Pattern.compile("^[A-Z]{3}$");
    private static final Pattern DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    private static final String PASSENGERS = "passengers";
    private static final Map<Passengers.Count, String> PASSENGER_NAMES = Map.of(
            Passengers.Count.ADULTS, "passengers.adults",
            Passengers.Count.CHILDREN, "passengers.children",
            Passengers.Count.INFANTS, "passengers.infants",
            Passengers.Count.TOTAL, PASSENGERS);

    private final Predicate<String> knownAirport;
    private final Clock clock;

    public SearchRequestValidator(Predicate<String> knownAirport, Clock clock) {
        this.knownAirport = knownAirport;
        this.clock = clock;
    }

    /**
     * What the client sent, before any rule was checked. A missing value is {@code null}.
     *
     * @param wrongType names of the fields that were present with a value of another type, for example text for a
     *     count; their value here is {@code null}
     */
    public record Input(
            String origin,
            String destination,
            String departureDate,
            String returnDate,
            PassengerCounts passengers,
            String cabin,
            String currency,
            Set<String> wrongType) {}

    /** @throws InvalidRequestException with one entry per broken rule */
    public SearchRequest validate(Input input) {
        InputCheck check = new InputCheck(input.wrongType());

        boolean originValid = airport(check, "origin", input.origin());
        boolean destinationValid = airport(check, "destination", input.destination());
        if (originValid && destinationValid && input.origin().equals(input.destination())) {
            check.error("destination", "must be different from the origin");
        }
        LocalDate departure = departure(check, input.departureDate());
        LocalDate returnDate = returnDate(check, input.returnDate(), departure);
        if (check.present(PASSENGERS, input.passengers())) {
            check.passengers(input.passengers(), PASSENGER_NAMES);
        }
        Optional<Cabin> cabin = Cabin.of(input.cabin());
        if (cabin.isEmpty() && check.present("cabin", input.cabin())) {
            check.error("cabin", "must be ECONOMY, PREMIUM_ECONOMY, BUSINESS or FIRST");
        }
        Optional<Currency> currency = check.currency(input.currency());

        check.throwIfInvalid();
        return new SearchRequest(
                input.origin(),
                input.destination(),
                departure,
                returnDate,
                input.passengers().toPassengers(),
                cabin.orElseThrow(),
                currency.orElseThrow());
    }

    private boolean airport(InputCheck check, String field, String code) {
        if (!check.present(field, code)) {
            return false;
        }
        if (!AIRPORT_CODE.matcher(code).matches()) {
            check.error(field, "must be an airport code of three uppercase letters");
            return false;
        }
        if (!knownAirport.test(code)) {
            check.error(field, "is not a known airport");
            return false;
        }
        return true;
    }

    private LocalDate departure(InputCheck check, String text) {
        if (!check.present("departureDate", text)) {
            return null;
        }
        LocalDate date = date(check, "departureDate", text);
        if (date == null) {
            return null;
        }
        LocalDate first = LocalDate.now(clock.withZone(LAST_ZONE_ON_EARTH));
        LocalDate last = LocalDate.now(clock.withZone(ZoneOffset.UTC)).plusDays(MAX_DAYS_AHEAD);
        if (date.isBefore(first) || date.isAfter(last)) {
            check.error("departureDate", "must be from today to " + MAX_DAYS_AHEAD + " days ahead");
        }
        return date;
    }

    private static LocalDate returnDate(InputCheck check, String text, LocalDate departure) {
        if (check.wrongType("returnDate") || text == null) {
            return null;
        }
        LocalDate date = date(check, "returnDate", text);
        if (date != null && departure != null && date.isBefore(departure)) {
            check.error("returnDate", "must be on or after the departure date");
        }
        return date;
    }

    private static LocalDate date(InputCheck check, String field, String text) {
        if (DATE.matcher(text).matches()) {
            try {
                return LocalDate.parse(text);
            } catch (DateTimeParseException e) {
                // an impossible date such as 2027-02-30 is reported below like any other unreadable one
            }
        }
        check.error(field, "must be a real date written as YYYY-MM-DD");
        return null;
    }
}
