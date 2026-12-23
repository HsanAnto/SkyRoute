package com.skyroute.ignav.adapters.in.web;

import com.skyroute.ignav.application.BookingLinkResult;
import com.skyroute.ignav.application.FindBookingLink;
import com.skyroute.ignav.application.OfferGone;
import com.skyroute.ignav.application.ProviderFailure;
import com.skyroute.ignav.domain.BookingToken;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** C2 {@code POST /internal/v1/offers/booking-link}. The token is in the body, so no access log can have it. */
@RestController
@RequestMapping("/internal/v1")
public class BookingLinkController {

    private final FindBookingLink findBookingLink;

    public BookingLinkController(FindBookingLink findBookingLink) {
        this.findBookingLink = findBookingLink;
    }

    @PostMapping(
            path = "/offers/booking-link",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public BookingLinkResultDto find(@RequestBody BookingLinkRequestDto request) {
        request.check();
        return switch (findBookingLink.find(new BookingToken(request.bookingToken()), request.slices())) {
            case BookingLinkResult result -> BookingLinkResultDto.from(result);
            case OfferGone gone -> throw new OfferUnavailableException(gone.realCall());
            case ProviderFailure failure -> throw new ProviderErrorException(failure.realCall());
        };
    }
}
