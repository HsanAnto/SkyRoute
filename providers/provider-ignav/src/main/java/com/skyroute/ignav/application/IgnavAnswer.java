package com.skyroute.ignav.application;

/**
 * What came back from one call, before deciding what it means. The client never throws for a failed call.
 *
 * @param realCall whether the call went to the real Ignav
 * @param content only for {@link End#CONTENT}
 * @param status {@code null} when no status arrived
 * @param code only for {@link End#ERROR}
 */
public record IgnavAnswer<T>(boolean realCall, End end, T content, Integer status, IgnavCode code) {

    private static final int OK = 200;

    public enum End {
        CONTENT,
        ERROR,
        UNREADABLE,
        TIMEOUT,
        UNREACHABLE
    }

    public static <T> IgnavAnswer<T> content(boolean realCall, T content) {
        return new IgnavAnswer<>(realCall, End.CONTENT, content, OK, null);
    }

    public static <T> IgnavAnswer<T> error(boolean realCall, int status, IgnavCode code) {
        return new IgnavAnswer<>(realCall, End.ERROR, null, status, code);
    }

    /** A success status arrived, so a real call was charged, but its content cannot be used. */
    public static <T> IgnavAnswer<T> unreadable(boolean realCall) {
        return new IgnavAnswer<>(realCall, End.UNREADABLE, null, OK, null);
    }

    public static <T> IgnavAnswer<T> timeout(boolean realCall) {
        return new IgnavAnswer<>(realCall, End.TIMEOUT, null, null, null);
    }

    public static <T> IgnavAnswer<T> unreachable(boolean realCall) {
        return new IgnavAnswer<>(realCall, End.UNREACHABLE, null, null, null);
    }

    /** The result of an answer that has no content. */
    CallResult failure(Operation operation) {
        return switch (end) {
            case ERROR -> CallResult.ofError(operation, status, code);
            case UNREADABLE -> CallResult.UNREADABLE;
            case TIMEOUT -> CallResult.TIMEOUT;
            case UNREACHABLE -> CallResult.UNREACHABLE;
            case CONTENT -> throw new IllegalStateException("The answer has content");
        };
    }
}
