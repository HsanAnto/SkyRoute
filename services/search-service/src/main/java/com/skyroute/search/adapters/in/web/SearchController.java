package com.skyroute.search.adapters.in.web;

import com.skyroute.search.application.SearchFlights;
import com.skyroute.search.domain.SearchResult;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** C1 {@code POST /api/v1/searches}. */
@RestController
public class SearchController {

    /** Tells the gateway what kind of search it was; the gateway removes it, so no browser sees it (C8, BR7.2). */
    static final String SUMMARY_HEADER = "X-Search-Summary";

    private final SearchFlights searchFlights;

    public SearchController(SearchFlights searchFlights) {
        this.searchFlights = searchFlights;
    }

    @PostMapping(
            path = "/api/v1/searches",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<SearchResultDto> search(@RequestBody JsonNode body) {
        if (!body.isObject()) {
            throw new UnreadableBodyException();
        }
        SearchResult result = searchFlights.search(SearchRequestReader.read(body));
        return ResponseEntity.ok()
                .header(SUMMARY_HEADER, result.summary().text())
                .body(SearchResultDto.from(result));
    }
}
