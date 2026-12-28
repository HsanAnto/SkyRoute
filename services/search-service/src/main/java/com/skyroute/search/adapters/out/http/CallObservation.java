package com.skyroute.search.adapters.out.http;

import io.micrometer.common.KeyValue;
import org.springframework.http.client.observation.ClientRequestObservationContext;
import org.springframework.http.client.observation.DefaultClientRequestObservationConvention;

/** Shows the template of an address in the span and never the address, which can hold an offer ID (NFR15.1). */
final class CallObservation extends DefaultClientRequestObservationConvention {

    @Override
    protected KeyValue requestUri(ClientRequestObservationContext context) {
        String template = context.getUriTemplate();
        return KeyValue.of("http.url", template == null ? KeyValue.NONE_VALUE : template);
    }
}
