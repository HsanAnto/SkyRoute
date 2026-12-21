package com.skyroute.search.adapters.in.web;

import com.skyroute.search.application.SearchUseCase;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** C1 {@code POST /api/v1/searches}, phase 0 stub (BR3.3). Reached only through the gateway. */
@RestController
@RequestMapping("/api/v1")
public class SearchController {

    private final SearchUseCase searchUseCase;

    public SearchController(SearchUseCase searchUseCase) {
        this.searchUseCase = searchUseCase;
    }

    @PostMapping(
            path = "/searches",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public SearchResultDto search(@Valid @RequestBody SearchRequestDto request) {
        return SearchResultDto.from(searchUseCase.search(request.toRequest()));
    }
}
