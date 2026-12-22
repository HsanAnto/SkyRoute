package com.skyroute.search.application;

import com.skyroute.search.domain.ProviderProfile;

/** A call to a provider without any limit; it cannot be created for a metered one. */
public record UnmeteredCall(ProviderProfile profile) implements CallAuthorization {

    public UnmeteredCall {
        if (profile.metered()) {
            throw new IllegalArgumentException(profile.provider() + " has limits and needs a reservation");
        }
    }
}
