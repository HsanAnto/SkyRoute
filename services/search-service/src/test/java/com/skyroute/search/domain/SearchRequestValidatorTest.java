package com.skyroute.search.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.skyroute.search.domain.SearchRequestValidator.Input;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** BR2.1 to BR2.6 with a fixed clock: 10:00 UTC is still the day before at UTC-12. */
class SearchRequestValidatorTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-22T10:00:00Z"), ZoneOffset.UTC);
    private static final Set<String> AIRPORTS = Set.of("BOG", "MAD", "SCL");

    private final SearchRequestValidator validator = new SearchRequestValidator(AIRPORTS::contains, CLOCK);

    private String origin = "BOG";
    private String destination = "MAD";
    private String departureDate = "2027-01-21";
    private String returnDate;
    private PassengerCounts passengers = new PassengerCounts(1, null, null);
    private String cabin = "ECONOMY";
    private String currency = "USD";
    private Set<String> wrongType = Set.of();

    @Test
    void acceptsAOneWaySearchAndCountsMissingChildrenAndInfantsAsZero() {
        SearchRequest request = validator.validate(input());

        assertThat(request)
                .isEqualTo(new SearchRequest(
                        "BOG",
                        "MAD",
                        LocalDate.of(2027, 1, 21),
                        null,
                        new Passengers(1, 0, 0),
                        Cabin.ECONOMY,
                        Currency.USD));
    }

    @Test
    void reportsEveryInvalidFieldAtOnce() {
        origin = "bogota";
        destination = "XXX";
        departureDate = "2027-02-30";
        returnDate = "soon";
        passengers = new PassengerCounts(0, 0, 1);
        cabin = "PREMIUM";
        currency = "GBP";

        assertThat(invalidFields())
                .containsExactly(
                        "origin",
                        "destination",
                        "departureDate",
                        "returnDate",
                        "passengers.adults",
                        "passengers.infants",
                        "cabin",
                        "currency");
    }

    @Test
    void reportsEveryMissingRequiredFieldUnderItsOwnName() {
        origin = destination = departureDate = cabin = currency = null;
        passengers = null;

        assertThat(invalidFields())
                .containsExactly("origin", "destination", "departureDate", "passengers", "cabin", "currency");
    }

    @Test
    void reportsAValueOfTheWrongTypeOnceUnderItsOwnName() {
        origin = null;
        passengers = new PassengerCounts(null, 0, null);
        wrongType = Set.of("origin", "passengers.adults", "passengers.infants", "returnDate");

        assertThat(errors())
                .extracting(FieldError::field)
                .containsExactly("origin", "returnDate", "passengers.adults", "passengers.infants");
        assertThat(errors()).extracting(FieldError::message).doesNotContain("is required");
    }

    @ParameterizedTest
    @CsvSource({"2026-12-21,true", "2026-12-20,false", "2027-11-17,true", "2027-11-18,false"})
    void limitsTheDepartureFromTodayAtUtcMinus12ToUtcTodayPlus330Days(String date, boolean valid) {
        departureDate = date;

        if (valid) {
            assertThat(validator.validate(input()).departureDate()).isEqualTo(LocalDate.parse(date));
        } else {
            assertThat(invalidFields()).containsExactly("departureDate");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"2027-01-21", "2029-01-01"})
    void acceptsAReturnOnTheSameDayAndHasNoUpperLimitForIt(String date) {
        returnDate = date;

        assertThat(validator.validate(input()).returnDate()).isEqualTo(LocalDate.parse(date));
    }

    @Test
    void refusesAReturnBeforeTheDeparture() {
        returnDate = "2027-01-20";

        assertThat(invalidFields()).containsExactly("returnDate");
    }

    @Test
    void refusesEqualAirportsOnTheDestination() {
        destination = "BOG";

        assertThat(invalidFields()).containsExactly("destination");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "bog", "BO", "BOGO", " BOG", "ZZZ"})
    void refusesAnythingThatIsNotAKnownAirportCode(String code) {
        origin = code;

        assertThat(invalidFields()).containsExactly("origin");
    }

    @Test
    void namesTheTotalWhenThereAreMoreThanNinePassengers() {
        passengers = new PassengerCounts(6, 4, 0);

        assertThat(invalidFields()).containsExactly("passengers");
    }

    @Test
    void messagesNeverRepeatWhatWasSent() {
        origin = "<script>";
        cabin = "<script>";
        departureDate = "<script>";

        assertThat(errors()).extracting(FieldError::message).noneMatch(message -> message.contains("script"));
    }

    private Input input() {
        return new Input(origin, destination, departureDate, returnDate, passengers, cabin, currency, wrongType);
    }

    private List<FieldError> errors() {
        return catchThrowableOfType(InvalidRequestException.class, () -> validator.validate(input()))
                .errors();
    }

    private List<String> invalidFields() {
        return errors().stream().map(FieldError::field).toList();
    }
}
