package com.skyroute.ignav.application;

/** The provider failed or answered badly; answered as {@code 502 /problems/provider-error} (C2). */
public class ProviderErrorException extends RuntimeException {

    public ProviderErrorException(String message, Throwable cause) {
        super(message, cause);
    }
}
