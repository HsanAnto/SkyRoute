package com.skyroute.search.application;

import com.skyroute.search.domain.RawOffer;
import java.util.Objects;

/**
 * How asking a provider for one of its offers ended (BR8.1, BR8.2). A failed call is an answer too.
 *
 * @param offer what the provider sent, not checked yet; {@code null} unless it was found
 */
public record LiveCheck(State state, RawOffer offer) {

    public enum State {
        FOUND,
        /** The provider no longer sells it. */
        GONE,
        /** It failed, did not answer in time or sent something that is not an offer. */
        FAILED
    }

    public static LiveCheck found(RawOffer offer) {
        return new LiveCheck(State.FOUND, Objects.requireNonNull(offer, "offer"));
    }

    public static LiveCheck gone() {
        return new LiveCheck(State.GONE, null);
    }

    public static LiveCheck failed() {
        return new LiveCheck(State.FAILED, null);
    }
}
