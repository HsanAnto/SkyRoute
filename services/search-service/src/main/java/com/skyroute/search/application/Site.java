package com.skyroute.search.application;

import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderProfile;
import java.util.Collection;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** One active provider: how it is treated and how it is asked. */
public record Site(ProviderProfile profile, ProviderSearchPort port) {

    static Map<Provider, Site> byProvider(Collection<Site> sites) {
        return sites.stream()
                .collect(Collectors.toUnmodifiableMap(site -> site.profile().provider(), Function.identity()));
    }
}
