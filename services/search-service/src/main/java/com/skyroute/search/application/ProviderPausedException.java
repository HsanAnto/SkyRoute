package com.skyroute.search.application;

/** The provider reached one of its usage limits, so a booking link cannot be looked up now (BR5.4). */
public class ProviderPausedException extends RuntimeException {

    public ProviderPausedException() {
        super("the provider reached a usage limit");
    }
}
