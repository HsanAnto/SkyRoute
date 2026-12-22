package com.skyroute.search.application;

import com.skyroute.search.domain.AirportDirectory;

/** The known airports, loaded when the service starts. */
public interface AirportsPort {

    AirportDirectory airports();
}
