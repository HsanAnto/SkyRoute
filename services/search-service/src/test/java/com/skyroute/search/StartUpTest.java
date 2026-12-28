package com.skyroute.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** A wrong file or setting stops the service with a message that names it (BR1.4, NFR13.2). */
@ExtendWith(OutputCaptureExtension.class)
class StartUpTest {

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "skyroute.search.ignav.lifetime-total=0    | skyroute.search.ignav.lifetimeTotal",
                "skyroute.search.ignav.daily-cap=0         | skyroute.search.ignav.dailyCap",
                "skyroute.search.ignav.failed-call-cap=-1  | skyroute.search.ignav.failedCallCap",
                "skyroute.search.ignav.cut-off-percent=101 | skyroute.search.ignav.cutOffPercent",
                "skyroute.search.ignav.daily-cap=many      | skyroute.search.ignav.daily-cap",
                "IGNAV_CALLS_ALREADY_USED=-1               | IGNAV_CALLS_ALREADY_USED must be a whole number of 0 or more",
                "IGNAV_CALLS_ALREADY_USED=two              | skyroute.search.ignav.calls-already-used",
                "skyroute.search.ignav.search-timeout=1s   | PROVIDER_SEARCH_TIMEOUT_MS",
                "skyroute.search.ignav.link-timeout=1s     | PROVIDER_LINK_TIMEOUT_MS",
                "skyroute.search.ignav.base-url=           | skyroute.search.ignav.baseUrl",
                "skyroute.search.exchange-rates-file=      | skyroute.search.exchangeRatesFile",
                "skyroute.search.exchange-rates-file=absent.yaml | absent.yaml: exchange-rate file not found"
            })
    void aWrongSettingStopsTheStartAndIsNamed(String setting, String named, CapturedOutput output) {
        assertThatThrownBy(() -> start("spring.data.redis.host=localhost", setting));

        assertThat(output)
                .contains("APPLICATION FAILED TO START")
                .contains(named)
                .doesNotContain("\tat java.base");
    }

    @Test
    void aStartWithoutARedisAddressNamesTheVariable(CapturedOutput output) {
        assertThatThrownBy(() -> start());

        assertThat(output).contains("REDIS_HOST");
    }

    /** BR6.2: a valid setting, so the service runs and says that Ignav will be skipped. */
    @Test
    void callsAlreadyUsedOverTheCutOffOnlyWarn(CapturedOutput output) {
        start("spring.data.redis.host=localhost", "spring.data.redis.port=1", "IGNAV_CALLS_ALREADY_USED=950");

        assertThat(output.getOut().lines().filter(line -> line.contains("calls already used reach the cut-off")))
                .singleElement()
                .asString()
                .contains("WARN", "IGNAV", "950", "900");
    }

    @Test
    void callsAlreadyUsedUnderTheCutOffSayNothing(CapturedOutput output) {
        start("spring.data.redis.host=localhost", "spring.data.redis.port=1", "IGNAV_CALLS_ALREADY_USED=899");

        assertThat(output).doesNotContain("calls already used");
    }

    private static void start(String... settings) {
        List<String> arguments = new ArrayList<>(
                List.of("--spring.profiles.active=test", "--server.port=0", "--management.server.port=0"));
        for (String setting : settings) {
            arguments.add("--" + setting.strip());
        }
        if (arguments.stream().noneMatch(argument -> argument.contains("base-url"))) {
            arguments.add("--skyroute.search.ignav.base-url=http://localhost:1");
        }
        SpringApplication.run(SearchServiceApplication.class, arguments.toArray(String[]::new))
                .close();
    }
}
