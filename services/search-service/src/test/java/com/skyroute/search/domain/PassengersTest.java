package com.skyroute.search.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** BR2.5: 1 to 9 passengers, at least one adult, no more infants than adults. */
class PassengersTest {

    @ParameterizedTest
    @CsvSource({"1,0,0", "9,0,0", "1,8,0", "4,1,4", "1,0,1"})
    void acceptsCountsInsideTheLimits(int adults, int children, int infants) {
        assertThat(Passengers.check(adults, children, infants)).isEmpty();
        assertThat(new Passengers(adults, children, infants).total()).isEqualTo(adults + children + infants);
    }

    @ParameterizedTest
    @CsvSource({
        "0,1,0,ADULTS",
        "-1,0,0,ADULTS",
        "1,-1,0,CHILDREN",
        "1,0,-1,INFANTS",
        "1,0,2,INFANTS",
        "10,0,0,TOTAL",
        "5,3,2,TOTAL",
        "1,2147483647,0,TOTAL"
    })
    void namesTheCountThatBreaksARule(int adults, int children, int infants, Passengers.Count expected) {
        assertThat(Passengers.check(adults, children, infants)).containsOnlyKeys(expected);
        assertThatIllegalArgumentException().isThrownBy(() -> new Passengers(adults, children, infants));
    }

    @Test
    void reportsEveryBrokenRuleAtOnce() {
        assertThat(Passengers.check(0, 9, 1))
                .containsOnlyKeys(Passengers.Count.ADULTS, Passengers.Count.INFANTS, Passengers.Count.TOTAL);
    }
}
