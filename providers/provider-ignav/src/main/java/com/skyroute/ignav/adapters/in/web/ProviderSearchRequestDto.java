package com.skyroute.ignav.adapters.in.web;

import com.skyroute.ignav.application.ProviderSearchQuery;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/** C2 ProviderSearchRequest as received on {@code POST /internal/v1/offers/search}. */
public record ProviderSearchRequestDto(
        @NotBlank String origin,
        @NotBlank String destination,
        @NotNull LocalDate departureDate,
        LocalDate returnDate,
        @NotNull @Valid PassengersDto passengers,
        @NotBlank String cabin,
        String preferredCurrency) {

    /** C2 passenger counts. */
    public record PassengersDto(
            @NotNull @Min(1) Integer adults,
            @Min(0) Integer children,
            @Min(0) Integer infants) {}

    ProviderSearchQuery toQuery() {
        return new ProviderSearchQuery(
                origin,
                destination,
                departureDate,
                returnDate,
                passengers.adults(),
                passengers.children() == null ? 0 : passengers.children(),
                passengers.infants() == null ? 0 : passengers.infants(),
                cabin,
                preferredCurrency);
    }
}
