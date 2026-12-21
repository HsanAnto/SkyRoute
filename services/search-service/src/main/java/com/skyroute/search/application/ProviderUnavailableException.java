package com.skyroute.search.application;

/** A provider call failed: connection error, error answer, malformed answer, or no answer within the budget. */
public class ProviderUnavailableException extends RuntimeException {

    /** Why the provider counts as failed; maps to the ProviderStatus states ERROR and TIMEOUT. */
    public enum Reason {
        ERROR,
        TIMEOUT
    }

    private final String provider;
    private final Reason reason;

    public ProviderUnavailableException(String provider, Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.provider = provider;
        this.reason = reason;
    }

    public String provider() {
        return provider;
    }

    public Reason reason() {
        return reason;
    }
}
