package com.skyroute.search.adapters.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.skyroute.search.domain.BookingLink;
import java.util.Optional;

/** C1 BookingLink: the link is present exactly when it is available. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record BookingLinkDto(boolean available, String bookingLink) {

    static BookingLinkDto from(Optional<BookingLink> link) {
        return new BookingLinkDto(link.isPresent(), link.map(BookingLink::value).orElse(null));
    }

    /** Hides the address, which can identify the traveler's search (NFR15.1). */
    @Override
    public String toString() {
        return "BookingLinkDto[available=" + available + "]";
    }
}
