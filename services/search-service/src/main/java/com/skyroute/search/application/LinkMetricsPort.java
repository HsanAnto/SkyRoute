package com.skyroute.search.application;

import com.skyroute.search.domain.BookingLink;
import com.skyroute.search.domain.PressOutcome;
import com.skyroute.search.domain.Provider;
import java.util.function.Supplier;

/** Measurements, the log line and the span of a press (BR5.9). */
public interface LinkMetricsPort {

    /**
     * How a press ended.
     *
     * @param link the link, or {@code null}
     * @param waited true when the answer came from the lookup of another press
     */
    record Press(PressOutcome outcome, BookingLink link, boolean waited) {}

    /** Runs a press inside its span and measures it, however it ends. */
    Press measure(Provider provider, Supplier<Press> press);
}
