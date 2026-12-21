package com.skyroute.ignav.domain;

/** Ignav answered an offer that cannot be mapped to C2; answered as {@code 502 /problems/provider-error}. */
public class InvalidIgnavOfferException extends RuntimeException {

    public InvalidIgnavOfferException(String message) {
        super(message);
    }
}
