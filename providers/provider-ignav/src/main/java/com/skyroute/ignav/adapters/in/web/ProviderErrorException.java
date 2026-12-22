package com.skyroute.ignav.adapters.in.web;

/** The call to Ignav failed; becomes a {@code 502}. */
class ProviderErrorException extends RuntimeException {

    private final boolean charged;

    /** @param charged whether the {@code 502} says {@code realCall: true}, so that search-service keeps the call */
    ProviderErrorException(boolean charged) {
        super("provider error", null, false, false);
        this.charged = charged;
    }

    boolean charged() {
        return charged;
    }
}
