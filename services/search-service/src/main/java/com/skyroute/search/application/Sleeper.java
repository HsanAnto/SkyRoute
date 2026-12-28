package com.skyroute.search.application;

import java.time.Duration;

/** Waits. The threads that wait are virtual, so that no thread of the machine waits with them. */
@FunctionalInterface
public interface Sleeper {

    void sleep(Duration duration) throws InterruptedException;
}
