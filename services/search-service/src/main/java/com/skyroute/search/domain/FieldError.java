package com.skyroute.search.domain;

/**
 * One broken input rule.
 *
 * @param field the field as the client names it, for example {@code passengers.adults}
 * @param message a fixed text; it never repeats what was sent
 */
public record FieldError(String field, String message) {}
