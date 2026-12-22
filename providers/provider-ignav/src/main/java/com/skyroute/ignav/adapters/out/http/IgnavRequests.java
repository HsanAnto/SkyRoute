package com.skyroute.ignav.adapters.out.http;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.skyroute.ignav.application.ProviderSearchQuery;
import com.skyroute.ignav.domain.BookingToken;
import com.skyroute.ignav.domain.Market;
import java.util.Locale;

/** What is sent to Ignav, with the names of its public specification. */
final class IgnavRequests {

    private IgnavRequests() {}

    /**
     * {@code OneWayRequest}, or {@code RoundTripRequest} when there is a return date.
     *
     * @param infantsOnLap every infant, because C2 does not say which of them has a seat
     * @param market the country whose prices are asked for
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record FareRequest(
            @JsonProperty("origin") String origin,
            @JsonProperty("destination") String destination,
            @JsonProperty("departure_date") String departureDate,
            @JsonProperty("return_date") String returnDate,
            @JsonProperty("adults") int adults,
            @JsonProperty("children") int children,
            @JsonProperty("infants_on_lap") int infantsOnLap,
            @JsonProperty("cabin_class") String cabinClass,
            @JsonProperty("allow_third_party") boolean allowThirdParty,
            @JsonProperty("market") String market) {

        static FareRequest of(ProviderSearchQuery query, boolean includeAgencies) {
            return new FareRequest(
                    query.origin(),
                    query.destination(),
                    query.departureDate().toString(),
                    query.returnDate() == null ? null : query.returnDate().toString(),
                    query.adults(),
                    query.children(),
                    query.infants(),
                    query.cabin().toLowerCase(Locale.ROOT),
                    includeAgencies,
                    Market.ofCurrency(query.preferredCurrency()).name());
        }
    }

    /** {@code BookingLinksRequest}. */
    record LinksRequest(
            @JsonProperty("ignav_id") String ignavId,
            @JsonProperty("allow_third_party") boolean allowThirdParty) {

        static LinksRequest of(BookingToken token, boolean includeAgencies) {
            return new LinksRequest(token.value(), includeAgencies);
        }

        /** Without the token. */
        @Override
        public String toString() {
            return "LinksRequest[allowThirdParty=" + allowThirdParty + "]";
        }
    }
}
