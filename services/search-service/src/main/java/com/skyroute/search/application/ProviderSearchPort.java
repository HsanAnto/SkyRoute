package com.skyroute.search.application;

import com.skyroute.search.domain.StubOffer;
import java.util.List;

/** Port to one provider adapter (C2). Implemented in {@code adapters/out/http}. */
public interface ProviderSearchPort {

    /**
     * Searches the provider within its time budget.
     *
     * @return the provider's offers, possibly empty
     * @throws ProviderUnavailableException when the provider fails, answers badly or does not answer in time
     */
    List<StubOffer> search(StubSearchRequest request);
}
