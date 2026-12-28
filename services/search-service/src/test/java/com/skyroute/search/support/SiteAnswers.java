package com.skyroute.search.support;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;

/**
 * What SerpApi and SkyRoute Air answer in tests. SerpApi has the first flight of Ignav's fixture for less and one of its
 * own; SkyRoute Air has a flight of its own.
 */
public final class SiteAnswers {

    public static final String AIR_ID = "SR101-flight_1";

    private static final String SERPAPI_LINK = "https://www.example.com/serp";

    private SiteAnswers() {}

    public static ResponseDefinitionBuilder ok(String body) {
        return aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody(body);
    }

    public static ResponseDefinitionBuilder serpApiOffers() {
        return ok("""
                {"provider":"SERPAPI","realCall":false,"offers":[
                  {"providerOfferId":"serp-001","price":{"amount":"980.00","currency":"USD"},
                   "bookingType":"REDIRECT","bookingLink":"%s","slices":[%s]},
                  {"providerOfferId":"serp-002","price":{"amount":"1400.00","currency":"USD"},
                   "bookingType":"REDIRECT","bookingLink":"%s/2","slices":[%s]}]}""".formatted(
                        SERPAPI_LINK,
                        flight("IB", "Iberia", "IB6586", "2027-01-20T15:35", "2027-01-21T08:20", 645),
                        SERPAPI_LINK,
                        flight("LH", "Lufthansa", "LH541", "2027-01-20T21:00", "2027-01-21T14:00", 660)));
    }

    public static ResponseDefinitionBuilder airOffers() {
        return ok("{\"provider\":\"SKYROUTE_AIR\",\"realCall\":false,\"offers\":[" + airOffer("1200.00") + "]}");
    }

    public static String airOffer(String amount) {
        return """
                {"providerOfferId":"%s","price":{"amount":"%s","currency":"USD"},"bookingType":"DIRECT",\
                "slices":[%s]}""".formatted(
                AIR_ID, amount, flight("SR", "SkyRoute Air", "SR101", "2027-01-20T10:00", "2027-01-21T02:20", 620));
    }

    private static String flight(
            String carrier, String name, String number, String departure, String arrival, int minutes) {
        return """
                {"origin":"BOG","destination":"MAD","durationMinutes":%d,"stops":0,"segments":[{"carrier":"%s",\
                "carrierName":"%s","flightNumber":"%s","origin":"BOG","destination":"MAD","departure":"%s",\
                "arrival":"%s"}]}""".formatted(minutes, carrier, name, number, departure, arrival);
    }
}
