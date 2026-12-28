package com.skyroute.search.adapters.out.http;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.skyroute.search.domain.BookingLink;
import com.skyroute.search.domain.RawOffer;
import com.skyroute.search.domain.RawOffer.RawSegment;
import com.skyroute.search.domain.RawOffer.RawSlice;
import com.skyroute.search.domain.SearchRequest;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.StreamSupport;
import tools.jackson.databind.JsonNode;

/**
 * C2 as search-service sends and reads it. The answer is read value by value and not into classes: a value of the
 * wrong type then costs one offer and not the whole answer (BR3.2). Unknown fields are ignored.
 */
final class ProviderContract {

    private static final int MAX_LINK_LENGTH = 2048;

    private ProviderContract() {}

    /** C2 ProviderSearchRequest. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ProviderSearchRequest(
            String origin,
            String destination,
            String departureDate,
            String returnDate,
            Passengers passengers,
            String cabin,
            String preferredCurrency) {

        static ProviderSearchRequest of(SearchRequest request) {
            return new ProviderSearchRequest(
                    request.origin(),
                    request.destination(),
                    request.departureDate().toString(),
                    request.returnDate() == null ? null : request.returnDate().toString(),
                    new Passengers(
                            request.passengers().adults(),
                            request.passengers().children(),
                            request.passengers().infants()),
                    request.cabin().name(),
                    request.currency().name());
        }
    }

    record Passengers(int adults, int children, int infants) {}

    /** C2 BookingLinkRequest. */
    record BookingLinkRequest(String bookingToken, int slices) {}

    /** The link of an answer, or nothing when it is absent, not secure or longer than C2 allows. */
    static Optional<BookingLink> bookingLink(JsonNode answer) {
        String link = text(answer, "bookingLink");
        return link != null && link.length() <= MAX_LINK_LENGTH ? BookingLink.of(link) : Optional.empty();
    }

    /** One offer as the provider sent it; an entry that is not an object becomes {@code null}. */
    static RawOffer offer(JsonNode offer) {
        if (!offer.isObject()) {
            return null;
        }
        JsonNode price = offer.path("price");
        return new RawOffer(
                text(offer, "providerOfferId"),
                text(price, "amount"),
                text(price, "currency"),
                text(offer, "bookingType"),
                text(offer, "bookingLink"),
                text(offer, "bookingToken"),
                list(offer.path("slices"), ProviderContract::slice));
    }

    private static RawSlice slice(JsonNode slice) {
        JsonNode duration = slice.path("durationMinutes");
        return new RawSlice(
                text(slice, "origin"),
                text(slice, "destination"),
                duration.isInt() ? duration.intValue() : null,
                list(slice.path("segments"), ProviderContract::segment));
    }

    private static RawSegment segment(JsonNode segment) {
        return new RawSegment(
                text(segment, "carrier"),
                text(segment, "carrierName"),
                text(segment, "flightNumber"),
                text(segment, "origin"),
                text(segment, "destination"),
                text(segment, "departure"),
                text(segment, "arrival"),
                text(segment, "aircraft"));
    }

    private static <T> List<T> list(JsonNode array, Function<JsonNode, T> read) {
        return array.isArray()
                ? StreamSupport.stream(array.spliterator(), false).map(read).toList()
                : null;
    }

    /** The value when it is true or false, otherwise {@code null}. */
    static Boolean truth(JsonNode object, String name) {
        JsonNode value = object.path(name);
        return value.isBoolean() ? value.booleanValue() : null;
    }

    private static String text(JsonNode object, String name) {
        JsonNode value = object.path(name);
        return value.isString() ? value.stringValue() : null;
    }
}
