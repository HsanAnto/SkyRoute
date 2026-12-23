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
        LOST,
        UNREACHABLE
    }

    public static <T> IgnavAnswer<T> content(boolean realCall, T content) {
        return new IgnavAnswer<>(realCall, End.CONTENT, content, OK, null);
    }

    public static <T> IgnavAnswer<T> error(boolean realCall, int status, IgnavCode code) {
        return new IgnavAnswer<>(realCall, End.ERROR, null, status, code);
    }

    /** A success status arrived, but its content cannot be used. */
    public static <T> IgnavAnswer<T> unreadable(boolean realCall) {
        return new IgnavAnswer<>(realCall, End.UNREADABLE, null, OK, null);
    }

    public static <T> IgnavAnswer<T> timeout(boolean realCall) {
        return new IgnavAnswer<>(realCall, End.TIMEOUT, null, null, null);
    }

    /** The connection was lost before a status, so Ignav may have received the request. */
    public static <T> IgnavAnswer<T> lost(boolean realCall) {
        return new IgnavAnswer<>(realCall, End.LOST, null, null, null);
    }

    /** No connection, so Ignav received nothing. */
    public static <T> IgnavAnswer<T> unreachable(boolean realCall) {
        return new IgnavAnswer<>(realCall, End.UNREACHABLE, null, null, null);
    }

    /** Whether a request was sent to the real Ignav. Such a call counts, whatever came back (ADR 0007). */
    boolean usesAllowance() {
        return realCall && end != End.UNREACHABLE;
    }

    /** The result of an answer that has no content. */
    CallResult failure(Operation operation) {
        return switch (end) {
            case ERROR -> CallResult.ofError(operation, status, code);
            case UNREADABLE -> CallResult.UNREADABLE;
            case TIMEOUT -> CallResult.TIMEOUT;
            case LOST -> CallResult.CONNECTION_LOST;
            case UNREACHABLE -> CallResult.UNREACHABLE;
            case CONTENT -> throw new IllegalStateException("The answer has content");
        };
    }
}
