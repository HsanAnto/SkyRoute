package com.skyroute.ignav.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

/** C2 ProviderOffer mapping of an Ignav-shaped offer (entities.md StubOffer). Written before the mapper. */
class IgnavOfferMapperTest {

    private static final IgnavLeg BOG_MAD =
            new IgnavLeg("IB", "Iberia", "IB6586", "BOG", "MAD", "2027-01-20T15:35", "2027-01-21T08:20", "A350");
    private static final IgnavLeg BOG_PTY =
            new IgnavLeg("CM", "Copa", "CM104", "BOG", "PTY", "2027-01-20T06:10", "2027-01-20T07:45", "B738");
    private static final IgnavLeg PTY_MAD =
            new IgnavLeg("CM", "Copa", "CM8", "PTY", "MAD", "2027-01-20T10:30", "2027-01-21T04:05", "B39M");

    private final IgnavOfferMapper mapper = new IgnavOfferMapper();

    private static IgnavFlight flight(String id, IgnavPrice price, List<IgnavLeg> legs) {
        return new IgnavFlight(id, price, "https://www.example.com/ignav/booking/" + id, 645, legs);
    }

    @Test
    void mapsAnIgnavOfferToARedirectProviderOfferWithOneSlice() {
        ProviderOffer offer =
                mapper.toProviderOffer(flight("ign-001", new IgnavPrice("1000.00", "USD"), List.of(BOG_MAD)));

        assertThat(offer.bookingType()).isEqualTo(ProviderOffer.REDIRECT);
        assertThat(offer.price().amount()).isEqualTo("1000.00");
        assertThat(offer.price().currency()).isEqualTo("USD");
        assertThat(offer.bookingLink()).isEqualTo("https://www.example.com/ignav/booking/ign-001");
        assertThat(offer.slices()).singleElement().satisfies(slice -> {
            assertThat(slice.origin()).isEqualTo("BOG");
            assertThat(slice.destination()).isEqualTo("MAD");
            assertThat(slice.durationMinutes()).isEqualTo(645);
            assertThat(slice.stops()).isZero();
            assertThat(slice.segments()).singleElement().satisfies(segment -> {
                assertThat(segment.carrier()).isEqualTo("IB");
                assertThat(segment.flightNumber()).isEqualTo("IB6586");
                assertThat(segment.departure()).isEqualTo("2027-01-20T15:35");
            });
        });
    }

    @Test
    void prefixesTheProviderOfferIdWithStub() {
        ProviderOffer offer =
                mapper.toProviderOffer(flight("ign-001", new IgnavPrice("1000.00", "USD"), List.of(BOG_MAD)));

        assertThat(offer.providerOfferId()).isEqualTo("stub_ign-001");
    }

    @Test
    void connectingLegsBecomeOneSliceWithStops() {
        ProviderOffer offer =
                mapper.toProviderOffer(flight("ign-003", new IgnavPrice("870.5", "USD"), List.of(BOG_PTY, PTY_MAD)));

        assertThat(offer.price().amount()).isEqualTo("870.50");
        assertThat(offer.slices().getFirst().origin()).isEqualTo("BOG");
        assertThat(offer.slices().getFirst().destination()).isEqualTo("MAD");
        assertThat(offer.slices().getFirst().stops()).isEqualTo(1);
        assertThat(offer.slices().getFirst().segments()).hasSize(2);
    }

    @Test
    void rejectsAnOfferWithoutAPrice() {
        assertThatThrownBy(() -> mapper.toProviderOffer(flight("ign-004", null, List.of(BOG_MAD))))
                .isInstanceOf(InvalidIgnavOfferException.class)
                .hasMessageContaining("price");
    }

    @Test
    void rejectsAPriceThatIsNotADecimalOrHasNoCurrency() {
        assertThatThrownBy(
                        () -> mapper.toProviderOffer(flight("ign-005", new IgnavPrice("1e3", "USD"), List.of(BOG_MAD))))
                .isInstanceOf(InvalidIgnavOfferException.class);
        assertThatThrownBy(() ->
                        mapper.toProviderOffer(flight("ign-006", new IgnavPrice("10.005", "USD"), List.of(BOG_MAD))))
                .isInstanceOf(InvalidIgnavOfferException.class);
        assertThatThrownBy(() ->
                        mapper.toProviderOffer(flight("ign-007", new IgnavPrice("10.00", null), List.of(BOG_MAD))))
                .isInstanceOf(InvalidIgnavOfferException.class);
    }

    @Test
    void rejectsAnOfferWithoutIdOrLegs() {
        assertThatThrownBy(() -> mapper.toProviderOffer(flight(null, new IgnavPrice("1.00", "USD"), List.of(BOG_MAD))))
                .isInstanceOf(InvalidIgnavOfferException.class);
        assertThatThrownBy(() -> mapper.toProviderOffer(flight("ign-008", new IgnavPrice("1.00", "USD"), List.of())))
                .isInstanceOf(InvalidIgnavOfferException.class);
    }
}
