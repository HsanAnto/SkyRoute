package com.skyroute.search.adapters.out.reference;

import com.skyroute.search.application.AirportsPort;
import com.skyroute.search.domain.Airport;
import com.skyroute.search.domain.AirportDirectory;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The dated airport snapshot bundled with the service (BR1.4), read once at start. Its source, license and rebuild
 * steps are in {@code airports-source.txt} beside it.
 */
public class AirportSnapshot implements AirportsPort {

    public static final String FILE = "/airports.tsv";

    private static final int COLUMNS = 5;

    private final AirportDirectory directory;

    /** @throws ReferenceDataException if the file is missing, empty or has a wrong line */
    public AirportSnapshot(String file) {
        try (InputStream in = AirportSnapshot.class.getResourceAsStream(file)) {
            if (in == null) {
                throw new ReferenceDataException(file, "not found");
            }
            directory = read(file, new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new ReferenceDataException(file, "not readable");
        }
    }

    @Override
    public AirportDirectory airports() {
        return directory;
    }

    private static AirportDirectory read(String file, BufferedReader reader) throws IOException {
        List<Airport> airports = new ArrayList<>();
        int number = 0;
        for (String line = reader.readLine(); line != null; line = reader.readLine()) {
            number++;
            String[] columns = line.split("\t", -1);
            try {
                if (columns.length != COLUMNS) {
                    throw new IllegalArgumentException("expected " + COLUMNS + " columns");
                }
                airports.add(
                        new Airport(columns[0], columns[1], columns[2], columns[3], Airport.Size.valueOf(columns[4])));
            } catch (IllegalArgumentException e) {
                throw new ReferenceDataException(file, "line " + number + ": " + e.getMessage());
            }
        }
        if (airports.isEmpty()) {
            throw new ReferenceDataException(file, "has no airports");
        }
        return new AirportDirectory(airports);
    }
}
