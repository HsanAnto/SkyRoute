package com.skyroute.ignav.adapters.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.skyroute.ignav.application.BookingLinkResult;

/** C2 BookingLinkResult as answered; {@code bookingLink} is present exactly when {@code available} is true. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record BookingLinkResultDto(String provider, boolean realCall, boolean available, String bookingLink) {

    static BookingLinkResultDto from(BookingLinkResult result) {
        return new BookingLinkResultDto(
                ProviderSearchResultDto.IGNAV,
                result.realCall(),
                result.link() != null,
                result.link() == null ? null : result.link().value());
    }

    /** Without the link. */
    @Override
    public String toString() {
        return "BookingLinkResultDto[available=" + available + "]";
    }
}
