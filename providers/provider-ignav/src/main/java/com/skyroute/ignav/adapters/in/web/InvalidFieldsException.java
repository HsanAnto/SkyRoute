package com.skyroute.ignav.adapters.in.web;

import java.util.List;

/** Fields that are valid one by one but not together, or whose value must not appear in a library's message. */
class InvalidFieldsException extends RuntimeException {

    private final transient List<FieldError> errors;

    InvalidFieldsException(List<FieldError> errors) {
        super("invalid fields", null, false, false);
        this.errors = List.copyOf(errors);
    }

    /** @param message a fixed text; it never repeats the value */
    record FieldError(String field, String message) {}

    List<FieldError> errors() {
        return errors;
    }
}
