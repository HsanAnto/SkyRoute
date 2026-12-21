package com.skyroute.ignav.application;

/** The call to Ignav failed: connection error, error answer, malformed answer or no answer within the budget. */
public class IgnavUnavailableException extends RuntimeException {

    public IgnavUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
