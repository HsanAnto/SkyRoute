package com.skyroute.search.config;

import com.skyroute.search.application.Site;
import com.skyroute.search.domain.ProviderProfile;
import java.util.List;

/** The providers that are switched on, in their fixed order. */
record ActiveSites(List<Site> sites) {

    ActiveSites {
        sites = List.copyOf(sites);
    }

    List<ProviderProfile> profiles() {
        return sites.stream().map(Site::profile).toList();
    }
}
