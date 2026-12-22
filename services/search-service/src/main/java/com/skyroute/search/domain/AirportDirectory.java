package com.skyroute.search.domain;

import java.text.Normalizer;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The known airports, prepared once for searching (BR1.1 to BR1.3). A query scans the whole array: a few thousand
 * rows need no index.
 */
public class AirportDirectory {

    static final int MAX_SUGGESTIONS = 10;
    static final int MIN_QUERY_LENGTH = 2;

    private static final Pattern ACCENTS = Pattern.compile("\\p{M}+");

    private final Map<String, Airport> byCode = new LinkedHashMap<>();
    private final Entry[] entries;

    /** Of two airports with the same code, keeps the larger one, and the first one when they are equal. */
    public AirportDirectory(Collection<Airport> airports) {
        if (airports.isEmpty()) {
            throw new IllegalArgumentException("the airport list is empty");
        }
        for (Airport airport : airports) {
            byCode.merge(
                    airport.iataCode(),
                    airport,
                    (kept, other) -> other.size().compareTo(kept.size()) < 0 ? other : kept);
        }
        entries = byCode.values().stream().map(Entry::new).toArray(Entry[]::new);
    }

    public int size() {
        return entries.length;
    }

    public boolean contains(String iataCode) {
        return byCode.containsKey(iataCode);
    }

    /** At most 10 airports whose code, city or name starts with the query; none when it is under 2 characters. */
    public List<Airport> suggest(String query) {
        String start = plain(query.strip());
        if (start.length() < MIN_QUERY_LENGTH) {
            return List.of();
        }
        return Stream.of(entries)
                .map(entry -> entry.match(start))
                .filter(Objects::nonNull)
                .sorted(Suggestion.ORDER)
                .limit(MAX_SUGGESTIONS)
                .map(Suggestion::airport)
                .toList();
    }

    /** Lowercase and without accents, so that {@code bogota} finds {@code Bogotá}. */
    private static String plain(String text) {
        String withoutAccents =
                ACCENTS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD)).replaceAll("");
        // Letters that Unicode does not split into a base letter and an accent.
        return withoutAccents
                .toLowerCase(Locale.ROOT)
                .replace('ø', 'o')
                .replace('ł', 'l')
                .replace('đ', 'd')
                .replace('ı', 'i')
                .replace("ß", "ss")
                .replace("æ", "ae")
                .replace("œ", "oe");
    }

    /** How well an airport matches, best first. */
    private enum Match {
        EXACT_CODE,
        CODE,
        CITY,
        NAME
    }

    /** @param city the city as it is compared: lowercase and without accents */
    private record Suggestion(Airport airport, String city, Match match) {

        static final Comparator<Suggestion> ORDER = Comparator.comparing(Suggestion::match)
                .thenComparing(suggestion -> suggestion.airport().size())
                .thenComparing(Suggestion::city)
                .thenComparing(suggestion -> suggestion.airport().iataCode());
    }

    private static final class Entry {

        private final Airport airport;
        private final String code;
        private final String city;
        private final String name;

        Entry(Airport airport) {
            this.airport = airport;
            this.code = plain(airport.iataCode());
            this.city = plain(airport.city());
            this.name = plain(airport.name());
        }

        Suggestion match(String start) {
            if (code.equals(start)) {
                return new Suggestion(airport, city, Match.EXACT_CODE);
            }
            if (code.startsWith(start)) {
                return new Suggestion(airport, city, Match.CODE);
            }
            if (city.startsWith(start)) {
                return new Suggestion(airport, city, Match.CITY);
            }
            if (name.startsWith(start)) {
                return new Suggestion(airport, city, Match.NAME);
            }
            return null;
        }
    }
}
