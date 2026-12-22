package com.skyroute.ignav.adapters.in.web;

import com.skyroute.ignav.adapters.in.web.InvalidFieldsException.FieldError;
import com.skyroute.ignav.application.ProviderSearchQuery;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * C2 ProviderSearchRequest as received on {@code POST /internal/v1/offers/search}. It is checked completely, because
 * a wrong request sent on would use a call of the allowance for nothing (BR2.1).
 */
public record ProviderSearchRequestDto(
        @NotNull @Pattern(regexp = AIRPORT, message = AIRPORT_MESSAGE)
        String origin,

        @NotNull @Pattern(regexp = AIRPORT, message = AIRPORT_MESSAGE)
        String destination,

        @NotNull LocalDate departureDate,
        LocalDate returnDate,
        @NotNull @Valid PassengersDto passengers,

        @NotNull @Pattern(regexp = "ECONOMY|PREMIUM_ECONOMY|BUSINESS|FIRST", message = "is not a cabin")
        String cabin,

        @Pattern(regexp = "[A-Z]{3}", message = "must be a currency code of 3 uppercase letters")
        String preferredCurrency) {

    private static final String AIRPORT = "[A-Z]{3}";
    private static final String AIRPORT_MESSAGE = "must be an airport code of 3 uppercase letters";
    private static final int MAX_PASSENGERS = 9;

    /** C2 passenger counts. */
    public record PassengersDto(
            @NotNull @Min(1) @Max(MAX_PASSENGERS) Integer adults,
            @Min(0) @Max(MAX_PASSENGERS) Integer children,
            @Min(0) @Max(MAX_PASSENGERS) Integer infants) {}

    /** @throws InvalidFieldsException when the fields do not fit together */
    ProviderSearchQuery toQuery() {
        int children = passengers.children() == null ? 0 : passengers.children();
        int infants = passengers.infants() == null ? 0 : passengers.infants();
        List<FieldError> errors = new ArrayList<>();
        if (origin.equals(destination)) {
            errors.add(new FieldError("destination", "must be different from origin"));
        }
        if (returnDate != null && returnDate.isBefore(departureDate)) {
            errors.add(new FieldError("returnDate", "must not be before departureDate"));
        }
        if (infants > passengers.adults()) {
            errors.add(new FieldError("passengers.infants", "must not be more than adults"));
        }
        if (passengers.adults() + children + infants > MAX_PASSENGERS) {
            errors.add(new FieldError("passengers", "must be at most 9 in total"));
        }
        if (!errors.isEmpty()) {
            throw new InvalidFieldsException(errors);
        }
        return new ProviderSearchQuery(
                origin,
                destination,
                departureDate,
                returnDate,
                passengers.adults(),
                children,
                infants,
                cabin,
                preferredCurrency);
    }
}
