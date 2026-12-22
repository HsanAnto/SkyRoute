package com.skyroute.ignav.adapters.out.http;

import java.util.List;

/** Answers in the format of Ignav's specification, each with one value that a test changes. */
public final class IgnavJson {

    public static final String SEGMENT = """
            {"marketing_carrier_code":"IB","marketing_carrier_name":"Iberia","flight_number":"6586",\
            "operating_carrier_code":"IB","operating_carrier_name":"Iberia","departure_airport":"BOG",\
            "departure_time_local":"2027-01-20T15:35:00","departure_timezone":"America/Bogota",\
            "departure_time_utc":"2027-01-20T20:35:00Z","arrival_airport":"MAD",\
            "arrival_time_local":"2027-01-21T08:20:00","arrival_timezone":"Europe/Madrid",\
            "arrival_time_utc":"2027-01-21T07:20:00Z","duration_minutes":645,"aircraft":"Airbus A350"}""";

    public static final String LEG = "{\"duration_minutes\":645,\"segments\":[" + SEGMENT + "]}";

    private IgnavJson() {}

    public static String itinerary(String token, String amount) {
        return """
                {"cabin_class":"economy","has_mixed_carriers":false,"ignav_id":"%s","outbound":%s,\
                "price":{"amount":%s,"currency":"USD","status":"verified"}}""".formatted(token, LEG, amount);
    }

    public static String fares(String... itineraries) {
        return """
                {"origin":"BOG","destination":"MAD","departure_date":"2027-01-20","itineraries":[%s],\
                "observed_at":"2026-12-22T10:00:00Z"}""".formatted(String.join(",", itineraries));
    }

    public static String link(String type, String specificity, String amount, String url) {
        return """
                {"provider_name":"Iberia","provider_type":"%s","specificity":"%s",\
                "price":{"amount":%s,"currency":"USD","status":"verified"},"url":"%s"}""".formatted(type, specificity, amount, url);
    }

    public static String purchase(List<String> legs, String... links) {
        return "{\"legs\":[\"" + String.join("\",\"", legs) + "\"],\"links\":[" + String.join(",", links) + "]}";
    }

    public static String links(String... purchases) {
        return """
                {"itinerary":{"outbound":%s,"price":{"amount":1000,"currency":"USD","status":"verified"}},\
                "booking_options":[%s]}""".formatted(LEG, String.join(",", purchases));
    }

    public static String error(String code) {
        return """
                {"error":{"type":"not_found","code":"%s","message":"marker-message"}}""".formatted(code);
    }
}
