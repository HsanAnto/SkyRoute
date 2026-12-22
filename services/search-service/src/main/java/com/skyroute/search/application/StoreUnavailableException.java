package com.skyroute.search.application;

/** The store of results and counters failed or did not answer in time (BR5.6, BR7.4). */
public class StoreUnavailableException extends RuntimeException {

    public StoreUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
