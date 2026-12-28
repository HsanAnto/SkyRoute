package com.skyroute.search.domain;

import static com.skyroute.search.domain.Provider.IGNAV;
import static com.skyroute.search.domain.Provider.SERPAPI;
import static com.skyroute.search.domain.Provider.SKYROUTE_AIR;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** BR7.2: one of four values; stored only when every site that can be stored answered from the store. */
class SearchSummaryTest {

    private static final ProviderProfile IGNAV_PROFILE = profile(IGNAV, Duration.ofMinutes(30));
    private static final ProviderProfile SERPAPI_PROFILE = profile(SERPAPI, Duration.ofMinutes(30));
    private static final ProviderProfile AIR_PROFILE = profile(SKYROUTE_AIR, null);
    private static final List<ProviderProfile> ALL = List.of(IGNAV_PROFILE, SERPAPI_PROFILE, AIR_PROFILE);

    private static final ProviderOutcome IGNAV_STORED = new ProviderOutcome(IGNAV, ProviderStatus.OK, 2, true, 3);
    private static final ProviderOutcome SERPAPI_STORED = new ProviderOutcome(SERPAPI, ProviderStatus.OK, 0, true, 3);
    private static final ProviderOutcome SERPAPI_LIVE = new ProviderOutcome(SERPAPI, ProviderStatus.OK, 2, false, 900);
    private static final ProviderOutcome IGNAV_SKIPPED =
            new ProviderOutcome(IGNAV, ProviderStatus.SKIPPED_QUOTA, 0, false, 3);
    private static final ProviderOutcome AIR_LIVE = new ProviderOutcome(SKYROUTE_AIR, ProviderStatus.OK, 1, false, 100);

    @ParameterizedTest
    @CsvSource({
        "false, false, ONE_WAY;LIVE",
        "false, true, ONE_WAY;STORED",
        "true, false, ROUND_TRIP;LIVE",
        "true, true, ROUND_TRIP;STORED"
    })
    void hasExactlyFourValues(boolean roundTrip, boolean stored, String expected) {
        SearchRequest request = roundTrip ? roundTrip() : TestData.REQUEST;

        SearchSummary summary =
                SearchSummary.of(request, ALL, List.of(IGNAV_STORED, stored ? SERPAPI_STORED : SERPAPI_LIVE, AIR_LIVE));

        assertThat(summary.text()).isEqualTo(expected);
    }

    @Test
    void oneSiteThatCanBeStoredAndWasNotMakesItLive() {
        assertThat(source(ALL, IGNAV_SKIPPED, SERPAPI_STORED, AIR_LIVE)).isEqualTo(SearchSummary.Source.LIVE);
    }

    @Test
    void skyRouteAirDoesNotCount() {
        ProviderOutcome failed = new ProviderOutcome(SKYROUTE_AIR, ProviderStatus.ERROR, 0, false, 100);

        assertThat(source(ALL, IGNAV_STORED, SERPAPI_STORED, failed)).isEqualTo(SearchSummary.Source.STORED);
        assertThat(source(List.of(AIR_PROFILE), AIR_LIVE)).isEqualTo(SearchSummary.Source.LIVE);
    }

    @Test
    void onlyActiveSitesCount() {
        assertThat(source(List.of(IGNAV_PROFILE), IGNAV_STORED)).isEqualTo(SearchSummary.Source.STORED);
    }

    private static SearchSummary.Source source(List<ProviderProfile> active, ProviderOutcome... outcomes) {
        return SearchSummary.of(TestData.REQUEST, active, Arrays.asList(outcomes))
                .source();
    }

    private static SearchRequest roundTrip() {
        SearchRequest oneWay = TestData.REQUEST;
        return new SearchRequest(
                oneWay.origin(),
                oneWay.destination(),
                oneWay.departureDate(),
                LocalDate.of(2027, 1, 28),
                oneWay.passengers(),
                oneWay.cabin(),
                oneWay.currency());
    }

    private static ProviderProfile profile(Provider provider, Duration cacheDuration) {
        return new ProviderProfile(provider, Duration.ofSeconds(4), cacheDuration, null, 0, null, null, null, 90);
    }
}
