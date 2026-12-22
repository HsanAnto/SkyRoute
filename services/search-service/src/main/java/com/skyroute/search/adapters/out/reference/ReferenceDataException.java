package com.skyroute.search.adapters.out.reference;

/** A file the service needs at start is missing or wrong. The message names the file and the problem. */
public class ReferenceDataException extends RuntimeException {

    public ReferenceDataException(String file, String problem) {
        super(file + ": " + problem);
    }
}
