package com.skyroute.search.adapters.out.reference;

import com.skyroute.search.application.RatesPort;
import com.skyroute.search.domain.Currency;
import com.skyroute.search.domain.ExchangeRates;
import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import java.util.regex.Pattern;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

/** The shared exchange-rate file (C7), read once at start and checked against the rules of its schema. */
public class ExchangeRatesFile implements RatesPort {

    private static final Pattern RATE = Pattern.compile("^[0-9]{1,15}(\\.[0-9]{1,15})?$");
    private static final String BASE = "USD";

    private final String file;
    private final ExchangeRates rates;

    /** @throws ReferenceDataException if the file is missing, not readable or breaks a rule */
    public ExchangeRatesFile(String file) {
        this.file = file;
        this.rates = check(load());
    }

    @Override
    public ExchangeRates rates() {
        return rates;
    }

    private Object load() {
        // SafeConstructor builds plain values only, never objects named in the file.
        Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
        try (Reader reader = Files.newBufferedReader(Path.of(file), StandardCharsets.UTF_8)) {
            return yaml.load(reader);
        } catch (IOException | InvalidPathException e) {
            throw wrong("exchange-rate file not found or not readable");
        } catch (YAMLException e) {
            throw wrong("not valid YAML");
        }
    }

    private ExchangeRates check(Object content) {
        if (!(content instanceof Map<?, ?> root)) {
            throw wrong("is empty or not a list of settings");
        }
        if (!(root.get("version") instanceof String version)) {
            throw wrong("version must be text in quotes");
        }
        if (!BASE.equals(root.get("base"))) {
            throw wrong("base must be " + BASE);
        }
        if (!(root.get("rates") instanceof Map<?, ?> values)) {
            throw wrong("rates are missing");
        }
        for (Object name : values.keySet()) {
            if (Currency.of(String.valueOf(name)).isEmpty()) {
                throw wrong("rates has an unknown currency: " + name);
            }
        }
        Map<Currency, BigDecimal> read = new EnumMap<>(Currency.class);
        for (Currency currency : Currency.values()) {
            if (!(values.get(currency.name()) instanceof String rate)
                    || !RATE.matcher(rate).matches()) {
                throw wrong("the rate of " + currency + " must be a decimal number in quotes");
            }
            read.put(currency, new BigDecimal(rate));
        }
        try {
            return new ExchangeRates(version, read);
        } catch (IllegalArgumentException e) {
            throw wrong(e.getMessage());
        }
    }

    private ReferenceDataException wrong(String problem) {
        return new ReferenceDataException(file, problem);
    }
}
