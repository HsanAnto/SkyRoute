package com.skyroute.search.adapters.in.web;

import com.skyroute.search.application.GetOffer;
import com.skyroute.search.domain.PassengerCounts;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** C1 {@code GET /api/v1/offers/{offerId}}. The counts are read as text, so that all errors come in one answer. */
@RestController
public class OfferController {

    private static final Pattern COUNT = Pattern.compile("^-?[0-9]{1,9}$");

    private final GetOffer getOffer;

    public OfferController(GetOffer getOffer) {
        this.getOffer = getOffer;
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
