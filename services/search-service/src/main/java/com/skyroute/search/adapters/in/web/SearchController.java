package com.skyroute.search.adapters.in.web;

import com.skyroute.search.application.SearchFlights;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** C1 {@code POST /api/v1/searches}. */
@RestController
public class SearchController {

    private final SearchFlights searchFlights;

    public SearchController(SearchFlights searchFlights) {
        this.searchFlights = searchFlights;
    }

    @PostMapping(
            path = "/api/v1/searches",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public SearchResultDto search(@RequestBody JsonNode body) {
        if (!body.isObject()) {
            throw new UnreadableBodyException();
        }
        return SearchResultDto.from(searchFlights.search(SearchRequestReader.read(body)));
    }
}
