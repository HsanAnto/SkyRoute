package com.skyroute.ignav.adapters.in.web;

import com.skyroute.ignav.application.ProviderFailure;
import com.skyroute.ignav.application.ProviderSearchResult;
import com.skyroute.ignav.application.SearchFares;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** C2 {@code POST /internal/v1/offers/search} for Ignav. Reachable only on the Compose network (not routed). */
@RestController
@RequestMapping("/internal/v1")
public class ProviderSearchController {

    private final SearchFares searchFares;

    public ProviderSearchController(SearchFares searchFares) {
        this.searchFares = searchFares;
    }

    @PostMapping(
            path = "/offers/search",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ProviderSearchResultDto search(@Valid @RequestBody ProviderSearchRequestDto request) {
        return switch (searchFares.search(request.toQuery())) {
            case ProviderSearchResult result -> ProviderSearchResultDto.from(result);
            case ProviderFailure failure -> throw new ProviderErrorException(failure.realCall());
        };
    }
}
