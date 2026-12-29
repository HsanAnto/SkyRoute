package com.skyroute.search.application;

import com.skyroute.search.domain.Provider;

/**
 * The part of one provider in a search. It is complete by itself and needs nothing from the others (BR1.3).
 *
 * @param run what the provider gave, or why it gave nothing
 * @param attempts calls made for this search: 0, 1, or 2 with a retry
 * @param searchFingerprint the search as this provider's results are stored; {@code null} when they never are
 * @param stored whether the search is stored now, so that its links can be asked for
 * @param latencyMs from the start of the search to the end of the calls, before settling and storing (NFR1.7)
 */
public record SiteAnswer(
        Provider provider, ProviderRun run, int attempts, String searchFingerprint, boolean stored, long latencyMs) {}
