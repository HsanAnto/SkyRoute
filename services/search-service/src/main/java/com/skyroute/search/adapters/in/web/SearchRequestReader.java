package com.skyroute.search.adapters.in.web;

import com.skyroute.search.domain.PassengerCounts;
import com.skyroute.search.domain.SearchRequestValidator;
import java.util.HashSet;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/**
 * Reads the body of {@code POST /searches} value by value, so that a value of the wrong type is reported under its own
 * field together with every other broken rule (BR2.1). A {@code null} counts as missing; unknown fields are ignored.
 */
final class SearchRequestReader {

    private final Set<String> wrongType = new HashSet<>();

    private SearchRequestReader() {}

    /** @param body a JSON object */
    static SearchRequestValidator.Input read(JsonNode body) {
        return new SearchRequestReader().input(body);
    }

    private SearchRequestValidator.Input input(JsonNode body) {
        return new SearchRequestValidator.Input(
                text(body, "origin"),
                text(body, "destination"),
                text(body, "departureDate"),
                text(body, "returnDate"),
                passengers(body.path("passengers")),
                text(body, "cabin"),
                text(body, "currency"),
                wrongType);
    }

    private PassengerCounts passengers(JsonNode passengers) {
        if (isMissing(passengers)) {
            return null;
        }
        if (!passengers.isObject()) {
            wrongType.add("passengers");
            return null;
        }
        return new PassengerCounts(
                count(passengers, "adults"), count(passengers, "children"), count(passengers, "infants"));
    }

    private Integer count(JsonNode passengers, String name) {
        JsonNode value = passengers.path(name);
        if (value.isInt()) {
            return value.intValue();
        }
        if (!isMissing(value)) {
            wrongType.add("passengers." + name);
        }
        return null;
    }

    private String text(JsonNode body, String name) {
        JsonNode value = body.path(name);
        if (value.isString()) {
            return value.stringValue();
        }
        if (!isMissing(value)) {
            wrongType.add(name);
        }
        return null;
    }

    private static boolean isMissing(JsonNode value) {
        return value.isMissingNode() || value.isNull();
    }
}
