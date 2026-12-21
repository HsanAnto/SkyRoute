package com.skyroute.search.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.skyroute.search.domain.Money;
import com.skyroute.search.domain.ProviderStatus;
import com.skyroute.search.domain.SearchStatus;
import com.skyroute.search.domain.Segment;
import com.skyroute.search.domain.Slice;
import com.skyroute.search.domain.StubOffer;
import com.skyroute.search.domain.StubSearchResult;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The stub use case with its port mocked (Mockito only for ports inside a service). */
class SearchUseCaseTest {

    private static final StubSearchRequest REQUEST =
            new StubSearchRequest("BOG", "MAD", LocalDate.of(2027, 1, 20), null, 1, 0, 0, "ECONOMY", "USD");

    private final ProviderSearchPort port = mock(ProviderSearchPort.class);

    @Test
    void wrapsTheProviderOffersInACompleteResultWithTheMeasuredLatency() {
        Clock clock = mock(Clock.class);
        when(clock.instant())
                .thenReturn(Instant.parse("2027-01-01T10:00:00.000Z"), Instant.parse("2027-01-01T10:00:00.240Z"));
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        StubOffer offer = StubOffer.fromProvider(
                "stub_ign-001",
                Money.of("1000.00", "USD"),
                null,
                new Slice(
                        "BOG",
                        "MAD",
                        645,
                        0,
                        List.of(new Segment(
                                "IB", null, "IB6586", "BOG", "MAD", "2027-01-20T15:35", "2027-01-21T08:20", null))));
        when(port.search(any())).thenReturn(List.of(offer));

        StubSearchResult result = new SearchUseCase(port, clock, () -> "search-42").search(REQUEST);

        assertThat(result.searchId()).isEqualTo("search-42");
        assertThat(result.status()).isEqualTo(SearchStatus.COMPLETE);
        assertThat(result.providers().getFirst().latencyMs()).isEqualTo(240L);
        assertThat(result.providers().getFirst().status()).isEqualTo(ProviderStatus.State.OK);
        assertThat(result.offers()).containsExactly(offer);
    }

    @Test
    void aFailedProviderMeansNoProviderAvailable() {
        when(port.search(any()))
                .thenThrow(new ProviderUnavailableException(
                        "IGNAV", ProviderUnavailableException.Reason.TIMEOUT, "no answer", null));

        assertThatThrownBy(() -> new SearchUseCase(port, Clock.systemUTC(), () -> "s").search(REQUEST))
                .isInstanceOf(NoProviderAvailableException.class)
                .hasMessageContaining("TIMEOUT");
    }

    @Test
    void anEmptyProviderAnswerIsStillComplete() {
        when(port.search(any())).thenReturn(List.of());

        StubSearchResult result = new SearchUseCase(port, Clock.systemUTC(), () -> "s").search(REQUEST);

        assertThat(result.status()).isEqualTo(SearchStatus.COMPLETE);
        assertThat(result.providers().getFirst().offers()).isZero();
    }
}
