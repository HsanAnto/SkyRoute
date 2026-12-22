package com.skyroute.ignav.application;

import java.util.function.Supplier;

/** Writes the log line, the metrics and the span of each call to Ignav. */
public interface IgnavCallsPort {

    /** Runs the call inside its span and records how it ended. */
    <T> T measure(Operation operation, Supplier<Measured<T>> call);

    /** What the use case answers, and what is recorded about it. */
    record Measured<T>(T answer, IgnavCall call) {}
}
