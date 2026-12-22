package com.skyroute.search.application;

import com.skyroute.search.domain.Airport;
import com.skyroute.search.domain.FieldError;
import com.skyroute.search.domain.InvalidRequestException;
import java.util.List;

/** Airport suggestions (WF1). The store is not used, so they also work while it is down. */
public class SuggestAirports {

    static final int MAX_QUERY_LENGTH = 60;

    private final AirportsPort airports;

    public SuggestAirports(AirportsPort airports) {
        this.airports = airports;
    }

    /** @throws InvalidRequestException if the query is missing or over 60 characters */
    public List<Airport> suggest(String query) {
        if (query == null) {
            throw new InvalidRequestException(List.of(new FieldError("query", "is required")));
        }
        if (query.length() > MAX_QUERY_LENGTH) {
            throw new InvalidRequestException(
                    List.of(new FieldError("query", "must have at most " + MAX_QUERY_LENGTH + " characters")));
        }
        return airports.airports().suggest(query);
    }
}
