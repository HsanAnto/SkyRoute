package com.skyroute.search.application;

/** No provider answered the search; answered as {@code 503 /problems/no-provider-available} (BR3.4, C1). */
public class NoProviderAvailableException extends RuntimeException {

    public NoProviderAvailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
