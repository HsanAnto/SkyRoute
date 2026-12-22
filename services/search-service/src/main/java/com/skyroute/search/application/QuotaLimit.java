package com.skyroute.search.application;

/** The limits of a provider (BR5.1, BR5.7). */
public enum QuotaLimit {
    LIFETIME(OutcomeReason.LIFETIME_LIMIT),
    MONTH(OutcomeReason.MONTH_LIMIT),
    DAY(OutcomeReason.DAY_LIMIT),
    FAILED(OutcomeReason.FAILED_CALLS_LIMIT);

    private final OutcomeReason reason;

    QuotaLimit(OutcomeReason reason) {
        this.reason = reason;
    }

    public OutcomeReason reason() {
        return reason;
    }
}
