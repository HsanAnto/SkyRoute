package com.skyroute.gateway.adapters.in.web;

import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Stands for a routing error whose own text must not be kept; it has the class names and the stack of the original.
 * It accepts no suppressed exceptions, because Reactor adds one that quotes the address of the request.
 */
final class RoutingFailure extends RuntimeException {

    private static final int MAX_CAUSES = 10;

    private final transient GatewayProblemHandler.Problem problem;

    RoutingFailure(Throwable original) {
        super(classNames(original), null, false, true);
        setStackTrace(original.getStackTrace());
        this.problem = GatewayProblemHandler.classify(original).orElse(GatewayProblemHandler.Problem.INTERNAL_ERROR);
    }

    private static String classNames(Throwable original) {
        return Stream.iterate(original, Objects::nonNull, Throwable::getCause)
                .limit(MAX_CAUSES)
                .map(cause -> cause.getClass().getName())
                .collect(Collectors.joining(", caused by "));
    }

    /** Never missing: the default handler would write the address to the log. */
    GatewayProblemHandler.Problem problem() {
        return problem;
    }
}
