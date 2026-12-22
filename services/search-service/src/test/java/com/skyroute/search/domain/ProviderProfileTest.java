package com.skyroute.search.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** BR5.2 and BR5.3: cut-offs of a provider, and the periods in UTC. */
class ProviderProfileTest {

    @Test
    void theCutOffIs90PercentOfTheTotalAndTheMonthAndTheFullDailyCap() {
        ProviderProfile profile = profile(1000, 250, 30, 30, 90);

        assertThat(profile.lifetimeCutOff()).hasValue(900);
        assertThat(profile.monthCutOff()).hasValue(225);
        assertThat(profile.dayCutOff()).hasValue(30);
        assertThat(profile.failedCutOff()).hasValue(30);
    }

    @ParameterizedTest
    @CsvSource({"999,899", "1,0", "11,9"})
    void theCutOffIsRoundedDown(int limit, int cutOff) {
        assertThat(profile(limit, null, null, null, 90).lifetimeCutOff()).hasValue(cutOff);
    }

    @Test
    void aProviderWithoutAnyLimitIsNotMetered() {
        ProviderProfile free = profile(null, null, null, null, 90);

        assertThat(free.metered()).isFalse();
        assertThat(free.lifetimeCutOff()).isEmpty();
        assertThat(profile(null, null, 30, null, 90).metered()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"0,30,90,lifetimeTotal", "1000,0,90,dailyCap", "1000,30,0,cutOffPercent", "1000,30,101,cutOffPercent"})
    void refusesALimitThatIsNotPositiveNamingIt(int lifetime, int daily, int percent, String name) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> profile(lifetime, null, daily, null, percent))
                .withMessageContaining(name);
    }

    @Test
    void periodsAreReadInUtc() {
        // 19:30 on 31 December in Bogota is already January in UTC.
        QuotaPeriods periods = QuotaPeriods.at(Instant.parse("2027-01-01T00:30:00Z"));

        assertThat(periods.month()).isEqualTo(YearMonth.of(2027, 1));
        assertThat(periods.day()).isEqualTo(LocalDate.of(2027, 1, 1));
    }

    @Test
    void keepsThisAndThePreviousMonthAndTodayAndYesterday() {
        QuotaPeriods periods = QuotaPeriods.at(Instant.parse("2027-01-01T00:30:00Z"));

        assertThat(periods.monthsToKeep()).containsExactly(YearMonth.of(2027, 1), YearMonth.of(2026, 12));
        assertThat(periods.daysToKeep()).containsExactly(LocalDate.of(2027, 1, 1), LocalDate.of(2026, 12, 31));
    }

    private static ProviderProfile profile(
            Integer lifetime, Integer monthly, Integer daily, Integer failed, int percent) {
        return new ProviderProfile(
                Provider.IGNAV,
                Duration.ofSeconds(3),
                Duration.ofMinutes(30),
                lifetime,
                monthly,
                daily,
                failed,
                percent);
    }
}
