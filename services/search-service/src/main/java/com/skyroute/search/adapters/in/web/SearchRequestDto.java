package com.skyroute.search.adapters.in.web;

import com.skyroute.search.application.StubSearchRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;

/** C1 SearchRequest as received on {@code POST /api/v1/searches}; validated against the C1 schema rules. */
public record SearchRequestDto(
        @NotNull @Pattern(regexp = "^[A-Z]{3}$", message = "must be a three-letter IATA code")
        String origin,

        @NotNull @Pattern(regexp = "^[A-Z]{3}$", message = "must be a three-letter IATA code")
        String destination,

        @NotNull LocalDate departureDate,
        LocalDate returnDate,
        @NotNull @Valid PassengersDto passengers,

        @NotNull
        @Pattern(
                regexp = "^(ECONOMY|PREMIUM_ECONOMY|BUSINESS|FIRST)$",
                message = "must be ECONOMY, PREMIUM_ECONOMY, BUSINESS or FIRST")
        String cabin,

        @NotNull @Pattern(regexp = "^(USD|EUR|COP)$", message = "must be USD, EUR or COP")
        String currency) {

    /** C1 Passengers. */
    public record PassengersDto(
            @NotNull @Min(1) @Max(9) Integer adults,
            @Min(0) @Max(8) Integer children,
            @Min(0) @Max(4) Integer infants) {}

    StubSearchRequest toRequest() {
        return new StubSearchRequest(
                origin,
                destination,
                departureDate,
                returnDate,
                passengers.adults(),
                passengers.children() == null ? 0 : passengers.children(),
                passengers.infants() == null ? 0 : passengers.infants(),
                cabin,
                currency);
    }
}
