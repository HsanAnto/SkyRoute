package com.skyroute.search.application;

import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.QuotaPeriods;
import java.util.Objects;

/**
 * One call taken from every limit of a provider before calling it. It ends once: kept or given back.
 *
 * @param provider the provider
 * @param periods the exact periods that were increased; settling uses them also after midnight (BR5.5)
 */
public record Reservation(Provider provider, QuotaPeriods periods) implements CallAuthorization {

    public Reservation {
        Objects.requireNonNull(provider, "provider");
        Objects.requireNonNull(periods, "periods");
    }
}
