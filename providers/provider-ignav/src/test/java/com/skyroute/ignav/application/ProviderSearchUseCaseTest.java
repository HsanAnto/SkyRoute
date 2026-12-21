package com.skyroute.ignav.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.skyroute.ignav.domain.IgnavFlight;
import com.skyroute.ignav.domain.IgnavLeg;
import com.skyroute.ignav.domain.IgnavOfferMapper;
import com.skyroute.ignav.domain.IgnavPrice;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The C2 use case with the Ignav port mocked. */
class ProviderSearchUseCaseTest {

    private static final ProviderSearchQuery QUERY =
            new ProviderSearchQuery("BOG", "MAD", LocalDate.of(2027, 1, 20), null, 1, 0, 0, "ECONOMY", "USD");
    private static final IgnavLeg LEG =
            new IgnavLeg("IB", "Iberia", "IB6586", "BOG", "MAD", "2027-01-20T15:35", "2027-01-21T08:20", "A350");

    private final IgnavSearchPort port = mock(IgnavSearchPort.class);

    @Test
    void mapsEveryFlightAndReportsRealCallFromConfiguration() {
        when(port.search(any()))
                .thenReturn(
                        List.of(new IgnavFlight("ign-001", new IgnavPrice("1000.00", "USD"), null, 645, List.of(LEG))));

        ProviderSearchResult result = new ProviderSearchUseCase(port, new IgnavOfferMapper(), false).search(QUERY);

        assertThat(result.provider()).isEqualTo("IGNAV");
        assertThat(result.realCall()).isFalse();
        assertThat(result.offers())
                .singleElement()
                .satisfies(offer -> assertThat(offer.providerOfferId()).isEqualTo("stub_ign-001"));
    }

    @Test
    void anUnavailableIgnavIsAProviderError() {
        when(port.search(any())).thenThrow(new IgnavUnavailableException("timeout", null));

        assertThatThrownBy(() -> new ProviderSearchUseCase(port, new IgnavOfferMapper(), false).search(QUERY))
                .isInstanceOf(ProviderErrorException.class);
    }

    @Test
    void anUnmappableOfferIsAProviderError() {
        when(port.search(any())).thenReturn(List.of(new IgnavFlight("ign-002", null, null, 1, List.of(LEG))));

        assertThatThrownBy(() -> new ProviderSearchUseCase(port, new IgnavOfferMapper(), false).search(QUERY))
                .isInstanceOf(ProviderErrorException.class)
                .hasMessageContaining("price");
    }
}
