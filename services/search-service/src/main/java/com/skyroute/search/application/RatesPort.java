package com.skyroute.search.application;

import com.skyroute.search.domain.ExchangeRates;

/** The fixed exchange rates, loaded when the service starts. */
public interface RatesPort {

    ExchangeRates rates();
}
