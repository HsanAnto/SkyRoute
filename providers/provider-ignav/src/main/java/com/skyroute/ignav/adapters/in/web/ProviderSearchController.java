package com.skyroute.ignav.adapters.in.web;

import com.skyroute.ignav.application.ProviderSearchUseCase;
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

    private final ProviderSearchUseCase searchUseCase;

    public ProviderSearchController(ProviderSearchUseCase searchUseCase) {
        this.searchUseCase = searchUseCase;
    }

    @PostMapping(
            path = "/offers/search",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ProviderSearchResultDto search(@Valid @RequestBody ProviderSearchRequestDto request) {
        return ProviderSearchResultDto.from(searchUseCase.search(request.toQuery()));
    }
}
