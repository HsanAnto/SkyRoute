package com.skyroute.search.domain;

/** How one provider did in a search (C1). */
public enum ProviderStatus {
    OK,
    TIMEOUT,
    ERROR,
    /** Not asked, because it failed repeatedly a moment ago (BR2.2). */
    CIRCUIT_OPEN,
    SKIPPED_QUOTA
}
