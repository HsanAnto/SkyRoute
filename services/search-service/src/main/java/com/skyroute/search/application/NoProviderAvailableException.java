package com.skyroute.search.application;

/** No provider answered the search or the link lookup, for another reason than its quota (BR3.4 of U2, BR5.7). */
public class NoProviderAvailableException extends RuntimeException {

    public NoProviderAvailableException() {
        super("no provider answered");
    }
}
