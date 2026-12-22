package com.skyroute.ignav.adapters.out.http;

import com.skyroute.ignav.application.IgnavCode;
import com.skyroute.ignav.application.LinkOptions;
import com.skyroute.ignav.domain.Itinerary;
import com.skyroute.ignav.domain.Itinerary.Flight;
import com.skyroute.ignav.domain.Itinerary.Leg;
import com.skyroute.ignav.domain.LinkCandidate;
import com.skyroute.ignav.domain.LinkCandidate.Direction;
import com.skyroute.ignav.domain.LinkCandidate.Precision;
import com.skyroute.ignav.domain.LinkCandidate.Seller;
import com.skyroute.ignav.domain.Money;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.StreamSupport;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the answers of Ignav as they arrive, one itinerary or purchase at a time, so an answer of 5 MB is never in
 * memory as a whole (NFR16.1). A value of the wrong type becomes {@code null} and costs one itinerary; an answer that
 * is broken as JSON costs everything, because the rest is lost.
 */
final class IgnavAnswers {

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    private IgnavAnswers() {}

    /** {@code FareSearchResponseModel}. */
    static <T> List<T> itineraries(InputStream body, Function<Itinerary, T> map) throws IOException {
        List<T> mapped = new ArrayList<>();
        boolean[] found = {false};
        try (JsonParser parser = JSON.createParser(body)) {
            readObject(parser, name -> {
                if (name.equals("itineraries")) {
                    found[0] = true;
                    readArray(parser, element -> mapped.add(map.apply(itinerary(element))));
                } else {
                    parser.skipChildren();
                }
            });
        }
        if (!found[0]) {
            throw new IOException("the answer has no itineraries");
        }
        return mapped;
    }

    /** {@code BookingOptionsResponseModel}. */
    static LinkOptions linkOptions(InputStream body) throws IOException {
        List<LinkCandidate> links = new ArrayList<>();
        boolean[] found = {false};
        String[] currency = {null};
        try (JsonParser parser = JSON.createParser(body)) {
            readObject(parser, name -> {
                switch (name) {
                    case "itinerary" -> {
                        JsonNode itinerary = parser.readValueAsTree();
                        currency[0] = text(itinerary.path("price"), "currency");
                    }
                    case "booking_options" -> {
                        found[0] = true;
                        readArray(parser, element -> addLinks(element, links));
                    }
                    default -> parser.skipChildren();
                }
            });
        }
        if (!found[0]) {
            throw new IOException("the answer has no booking options");
        }
        return new LinkOptions(currency[0], links);
    }

    /** The code of an {@code ErrorResponseModel}; its message is never read into a log or an answer. */
    static IgnavCode code(byte[] body) {
        try {
            String code = text(JSON.readTree(body).path("error"), "code");
            return switch (code) {
                case "route_not_found" -> IgnavCode.ROUTE_NOT_FOUND;
                case "unsupported_search" -> IgnavCode.UNSUPPORTED_SEARCH;
                case "itinerary_not_found" -> IgnavCode.ITINERARY_NOT_FOUND;
                case "ignav_id_not_found" -> IgnavCode.IGNAV_ID_NOT_FOUND;
                case null, default -> IgnavCode.UNKNOWN;
            };
        } catch (JacksonException e) {
            return IgnavCode.UNKNOWN;
        }
    }

    /** Reads or skips the value of a property; the parser is at its first token. */
    private interface PropertyReader {
        void read(String name) throws IOException;
    }

    private static void readObject(JsonParser parser, PropertyReader property) throws IOException {
        if (parser.nextToken() != JsonToken.START_OBJECT) {
            throw new IOException("the answer is not an object");
        }
        while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
            String name = parser.currentName();
            parser.nextToken();
            property.read(name);
        }
        if (parser.nextToken() != null) {
            throw new IOException("the answer has text after its end");
        }
    }

    private static void readArray(JsonParser parser, Consumer<JsonNode> element) throws IOException {
        if (parser.currentToken() != JsonToken.START_ARRAY) {
            throw new IOException("the answer has another value where a list belongs");
        }
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            element.accept(parser.readValueAsTree());
        }
    }

    private static Itinerary itinerary(JsonNode node) {
        if (!node.isObject()) {
            return null;
        }
        JsonNode price = node.path("price");
        return new Itinerary(
                text(node, "ignav_id"),
                text(node, "cabin_class"),
                number(price, "amount"),
                text(price, "currency"),
                leg(node.path("outbound")),
                leg(node.path("inbound")));
    }

    private static Leg leg(JsonNode node) {
        if (!node.isObject()) {
            return null;
        }
        JsonNode duration = node.path("duration_minutes");
        JsonNode segments = node.path("segments");
        return new Leg(
                duration.isInt() ? duration.intValue() : null,
                segments.isArray()
                        ? StreamSupport.stream(segments.spliterator(), false)
                                .map(IgnavAnswers::flight)
                                .toList()
                        : null);
    }

    private static Flight flight(JsonNode node) {
        return new Flight(
                text(node, "marketing_carrier_code"),
                text(node, "marketing_carrier_name"),
                text(node, "flight_number"),
                text(node, "departure_airport"),
                text(node, "arrival_airport"),
                text(node, "departure_time_local"),
                text(node, "arrival_time_local"),
                text(node, "departure_time_utc"),
                text(node, "arrival_time_utc"),
                text(node, "aircraft"));
    }

    private static void addLinks(JsonNode option, List<LinkCandidate> links) {
        Set<Direction> legs = EnumSet.noneOf(Direction.class);
        for (JsonNode leg : option.path("legs")) {
            switch (leg.isString() ? leg.stringValue() : "") {
                case "outbound" -> legs.add(Direction.OUTBOUND);
                case "inbound" -> legs.add(Direction.INBOUND);
                default -> {
                    // A direction we do not know does not make the purchase cover the trip.
                }
            }
        }
        for (JsonNode link : option.path("links")) {
            JsonNode price = link.path("price");
            links.add(new LinkCandidate(
                    legs,
                    seller(text(link, "provider_type")),
                    precision(text(link, "specificity")),
                    Money.of(number(price, "amount"), text(price, "currency")),
                    text(link, "url")));
        }
    }

    private static Seller seller(String type) {
        return switch (type) {
            case "airline" -> Seller.AIRLINE;
            case "third_party" -> Seller.AGENCY;
            case null, default -> null;
        };
    }

    private static Precision precision(String specificity) {
        return switch (specificity) {
            case "exact_flight" -> Precision.EXACT_FLIGHT;
            case "search_results" -> Precision.SEARCH_RESULTS;
            case null, default -> null;
        };
    }

    private static String text(JsonNode object, String name) {
        JsonNode value = object.path(name);
        return value.isString() ? value.stringValue() : null;
    }

    private static BigDecimal number(JsonNode object, String name) {
        JsonNode value = object.path(name);
        return value.isNumber() ? value.decimalValue() : null;
    }
}
