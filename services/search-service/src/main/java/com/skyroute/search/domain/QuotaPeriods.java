package com.skyroute.search.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;

/**
 * The UTC month and day a call is counted in (BR5.3). They are read once, when reserving, so that a call that ends
 * after midnight corrects the periods it was counted in.
 *
 * @param month UTC month
 * @param day UTC day
 */
public record QuotaPeriods(YearMonth month, LocalDate day) {

    public static QuotaPeriods at(Instant instant) {
        LocalDate day = LocalDate.ofInstant(instant, ZoneOffset.UTC);
        return new QuotaPeriods(YearMonth.from(day), day);
    }

    /** Counters of older months can be removed. */
    public List<YearMonth> monthsToKeep() {
        return List.of(month, month.minusMonths(1));
    }

    /** Counters of older days can be removed. */
    public List<LocalDate> daysToKeep() {
        return List.of(day, day.minusDays(1));
    }
}
