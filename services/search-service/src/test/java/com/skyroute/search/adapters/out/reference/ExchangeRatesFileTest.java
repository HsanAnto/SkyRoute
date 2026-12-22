package com.skyroute.search.adapters.out.reference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.skyroute.search.contract.OpenApiContract;
import com.skyroute.search.domain.Currency;
import com.skyroute.search.domain.ExchangeRates;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.dataformat.yaml.YAMLMapper;

/** The shared rate file (C7): the real one is valid, and every broken rule is reported with the file name. */
class ExchangeRatesFileTest {

    private static final Path SHARED = Path.of("..", "..", "infra", "config", "exchange-rates.yaml");
    private static final String VALID =
            "{version: \"2026-12-21\", base: USD, rates: {USD: \"1\", EUR: \"0.90\", COP: \"4000\"}}";

    @TempDir
    private Path directory;

    @Test
    void readsTheSharedFile() {
        assertThat(new ExchangeRatesFile(SHARED.toString()).rates())
                .isEqualTo(new ExchangeRates(
                        "2026-12-21",
                        Map.of(
                                Currency.USD, new BigDecimal("1"),
                                Currency.EUR, new BigDecimal("0.90"),
                                Currency.COP, new BigDecimal("4000"))));
    }

    @Test
    void theSharedFileConformsToItsSchema() throws IOException {
        assertThat(OpenApiContract.validateConfig("exchange-rates.schema.yaml", json(Files.readString(SHARED))))
                .isEmpty();
        assertThat(OpenApiContract.validateConfig(
                        "exchange-rates.schema.yaml", json(VALID.replace("\"0.90\"", "0.90"))))
                .isNotEmpty();
    }

    @Test
    void aMissingFileIsReportedByItsName() {
        String absent = directory.resolve("absent.yaml").toString();

        assertThatThrownBy(() -> new ExchangeRatesFile(absent))
                .isInstanceOf(ReferenceDataException.class)
                .hasMessage(absent + ": exchange-rate file not found or not readable");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            quoteCharacter = '\0',
            value = {
                VALID + " | | is empty or not a list of settings",
                "\"0.90\" | \"0\" | the rate of EUR must be greater than 0",
                "\"0.90\" | \"-1\" | the rate of EUR must be a decimal number in quotes",
                "\"0.90\" | 0.90 | the rate of EUR must be a decimal number in quotes",
                "EUR: \"0.90\", | | the rate of EUR must be a decimal number in quotes",
                "\"4000\" | \"4000\", GBP: \"0.8\" | rates has an unknown currency: GBP",
                "USD: \"1\" | USD: \"2\" | the rate of USD must be 1, because rates are per 1 USD",
                "base: USD | base: EUR | base must be USD",
                "\"2026-12-21\" | 2026-12-21 | version must be text in quotes",
                "rates: | other: | rates are missing",
                "}} | } | not valid YAML"
            })
    void aBrokenRuleIsReported(String valid, String broken, String problem) throws IOException {
        Path file = directory.resolve("rates.yaml");
        Files.writeString(file, VALID.replace(valid, broken == null ? "" : broken));

        assertThatThrownBy(() -> new ExchangeRatesFile(file.toString()))
                .isInstanceOf(ReferenceDataException.class)
                .hasMessage(file + ": " + problem);
    }

    private static String json(String yaml) {
        return new YAMLMapper().readTree(yaml).toString();
    }
}
