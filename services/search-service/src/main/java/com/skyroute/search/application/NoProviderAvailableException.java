package com.skyroute.search.application;

/** No provider answered the search and not all were skipped because of their quota (BR3.4). */
public class NoProviderAvailableException extends RuntimeException {

    public NoProviderAvailableException() {
        super("no provider answered");
    }
}
