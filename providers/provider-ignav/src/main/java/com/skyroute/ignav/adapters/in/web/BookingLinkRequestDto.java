package com.skyroute.ignav.adapters.in.web;

import com.skyroute.ignav.adapters.in.web.InvalidFieldsException.FieldError;
import com.skyroute.ignav.domain.BookingToken;
import java.util.ArrayList;
import java.util.List;

/**
 * C2 BookingLinkRequest as received on {@code POST /internal/v1/offers/booking-link}. It is checked here and not with
 * annotations, whose exceptions carry the rejected value: a token must reach no log.
 */
public record BookingLinkRequestDto(String bookingToken, Integer slices) {

    /** @throws InvalidFieldsException naming every invalid field, without its value */
    void check() {
        List<FieldError> errors = new ArrayList<>();
        if (!BookingToken.isValid(bookingToken)) {
            errors.add(new FieldError("bookingToken", "must be 1 to 2048 printable ASCII characters"));
        }
        if (slices == null || slices < 1 || slices > 2) {
            errors.add(new FieldError("slices", "must be 1 or 2"));
        }
        if (!errors.isEmpty()) {
            throw new InvalidFieldsException(errors);
        }
    }

    /** Without the token. */
    @Override
    public String toString() {
        return "BookingLinkRequestDto[slices=" + slices + "]";
    }
}
