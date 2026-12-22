package com.skyroute.search.adapters.in.web;

import com.skyroute.search.application.GetOffer;
import com.skyroute.search.application.RequestBookingLink;
import com.skyroute.search.domain.PassengerCounts;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * C1 {@code GET /api/v1/offers/{offerId}} and {@code POST /api/v1/offers/{offerId}/booking-link}. The passenger counts
 * are read as text, so that all errors come in one answer.
 */
@RestController
public class OfferController {

    private static final Pattern COUNT = Pattern.compile("^-?[0-9]{1,9}$");

    private final GetOffer getOffer;
    private final RequestBookingLink requestBookingLink;

    public OfferController(GetOffer getOffer, RequestBookingLink requestBookingLink) {
        this.getOffer = getOffer;
        this.requestBookingLink = requestBookingLink;
    }

    @GetMapping(path = "/api/v1/offers/{offerId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public OfferDto offer(
            @PathVariable String offerId,
            @RequestParam(required = false) String currency,
            @RequestParam(required = false) String adults,
            @RequestParam(required = false) String children,
            @RequestParam(required = false) String infants) {
        Set<String> wrongType = new HashSet<>();
        PassengerCounts passengers = new PassengerCounts(
                count("adults", adults, wrongType),
                count("children", children, wrongType),
                count("infants", infants, wrongType));
        return OfferDto.from(getOffer.get(new GetOffer.Query(offerId, currency, passengers, wrongType)));
    }

    /** Has no body, and one that is sent is not read. It is a POST so that following a link can never spend a call. */
    @PostMapping(path = "/api/v1/offers/{offerId}/booking-link", produces = MediaType.APPLICATION_JSON_VALUE)
    public BookingLinkDto bookingLink(@PathVariable String offerId) {
        return BookingLinkDto.from(requestBookingLink.press(offerId));
    }

    private static Integer count(String name, String text, Set<String> wrongType) {
        if (text == null) {
            return null;
        }
        if (!COUNT.matcher(text).matches()) {
            wrongType.add(name);
            return null;
        }
        return Integer.valueOf(text);
    }
}
