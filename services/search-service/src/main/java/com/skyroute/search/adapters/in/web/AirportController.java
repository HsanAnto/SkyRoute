package com.skyroute.search.adapters.in.web;

import com.skyroute.search.application.SuggestAirports;
import com.skyroute.search.domain.Airport;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** C1 {@code GET /api/v1/airports}. */
@RestController
public class AirportController {

    private final SuggestAirports suggestAirports;

    public AirportController(SuggestAirports suggestAirports) {
        this.suggestAirports = suggestAirports;
    }

    @GetMapping(path = "/api/v1/airports", produces = MediaType.APPLICATION_JSON_VALUE)
    public List<AirportDto> suggest(@RequestParam(required = false) String query) {
        return suggestAirports.suggest(query).stream().map(AirportDto::from).toList();
    }

    /** C1 Airport. */
    public record AirportDto(String iataCode, String name, String city, String country) {
        static AirportDto from(Airport airport) {
            return new AirportDto(airport.iataCode(), airport.name(), airport.city(), airport.country());
        }
    }
}
