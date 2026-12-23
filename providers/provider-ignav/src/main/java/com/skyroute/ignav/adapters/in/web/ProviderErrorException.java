package com.skyroute.ignav.adapters.in.web;

/** The call to Ignav failed; becomes a {@code 502}. */
class ProviderErrorException extends RuntimeException {

    private final boolean realCall;

    /** @param realCall whether the {@code 502} says {@code realCall: true}, so that search-service keeps the call */
    ProviderErrorException(boolean realCall) {
        super("provider error", null, false, false);
        this.realCall = realCall;
    }

    boolean realCall() {
        return realCall;
    }
}
