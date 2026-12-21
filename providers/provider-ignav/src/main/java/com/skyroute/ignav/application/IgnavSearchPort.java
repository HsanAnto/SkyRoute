package com.skyroute.ignav.application;

import com.skyroute.ignav.domain.IgnavFlight;
import java.util.List;

/** Port to the Ignav API (or its WireMock stand-in in phase 0). Implemented in {@code adapters/out/http}. */
public interface IgnavSearchPort {

    /**
     * @return the itineraries Ignav answered, possibly empty
     * @throws IgnavUnavailableException when Ignav fails, answers badly or does not answer within 2 s
     */
    List<IgnavFlight> search(ProviderSearchQuery query);
}
