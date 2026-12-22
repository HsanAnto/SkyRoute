package com.skyroute.search.application;

import java.util.Optional;

/** The answer to a reservation: the reservation, or the limit that was reached. */
public final class QuotaDecision {

    private final Reservation reservation;
    private final QuotaLimit reachedLimit;

    private QuotaDecision(Reservation reservation, QuotaLimit reachedLimit) {
        this.reservation = reservation;
        this.reachedLimit = reachedLimit;
    }

    public static QuotaDecision reserved(Reservation reservation) {
        return new QuotaDecision(reservation, null);
    }

    public static QuotaDecision refused(QuotaLimit reachedLimit) {
        return new QuotaDecision(null, reachedLimit);
    }

    public Optional<Reservation> reservation() {
        return Optional.ofNullable(reservation);
    }

    /** The limit that was reached; {@code null} when the call was reserved. */
    public QuotaLimit reachedLimit() {
        return reachedLimit;
    }
}
