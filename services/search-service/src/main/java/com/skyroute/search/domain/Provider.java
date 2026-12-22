package com.skyroute.search.domain;

import java.util.Arrays;
import java.util.Optional;

/** The providers SkyRoute knows (C1, C2). Redis keys and metric labels only use these names. */
public enum Provider {
    IGNAV,
    SERPAPI,
    SKYROUTE_AIR;

    public static Optional<Provider> of(String name) {
        return Arrays.stream(values())
                .filter(provider -> provider.name().equals(name))
                .findFirst();
    }
}
