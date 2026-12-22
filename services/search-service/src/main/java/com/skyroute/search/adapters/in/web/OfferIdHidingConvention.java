package com.skyroute.search.adapters.in.web;

import io.micrometer.common.KeyValue;
import org.springframework.http.server.observation.DefaultServerRequestObservationConvention;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.stereotype.Component;

/** Writes the route in place of the address of offer details, so that no span holds an offer ID (NFR15.1). */
@Component
public class OfferIdHidingConvention extends DefaultServerRequestObservationConvention {

    @Override
    protected KeyValue httpUrl(ServerRequestObservationContext context) {
        KeyValue url = super.httpUrl(context);
        return KeyValue.of(url.getKey(), OfferPath.hideId(url.getValue(), OfferPath.ROUTE));
    }
}
