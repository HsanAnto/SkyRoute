package com.skyroute.search.application;

import static com.skyroute.search.domain.TestData.RATES;
import static com.skyroute.search.domain.TestData.offer;
import static com.skyroute.search.domain.TestData.offerWithToken;
import static com.skyroute.search.domain.TestData.rawOffer;
import static com.skyroute.search.domain.TestData.stored;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.skyroute.search.domain.FieldError;
import com.skyroute.search.domain.InvalidRequestException;
import com.skyroute.search.domain.Offer;
import com.skyroute.search.domain.OfferId;
import com.skyroute.search.domain.PassengerCounts;
import com.skyroute.search.domain.Passengers;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.RawOffer;
import com.skyroute.search.domain.SearchKey;
import com.skyroute.search.domain.TestData;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** WF3: offer details come from the stored search, or from the provider when it is never stored. */
class GetOfferTest {

    private static final String FINGERPRINT = new SearchKey(Provider.IGNAV, TestData.REQUEST).fingerprint();
    private static final String ID = new OfferId(Provider.IGNAV, "ign-001", FINGERPRINT).text();
    private static final String LIVE_ID = new OfferId(Provider.SKYROUTE_AIR, "FL-7", null).text();
    private static final PassengerCounts ONE_ADULT = new PassengerCounts(1, null, null);
    private static final Instant EXPIRES = Instant.parse("2026-12-22T10:30:00Z");

    private final StoredResultsPort results = mock(StoredResultsPort.class);
    private final FakeSite ignav = new FakeSite(FakeSite.ignav());
    private final FakeSite air = new FakeSite(FakeSite.skyRouteAir());
    private final GetOffer getOffer = new GetOffer(List.of(ignav.site(), air.site()), results, () -> RATES);

    @BeforeEach
    void storeOneSearch() {
        when(results.read(Provider.IGNAV, FINGERPRINT))
                .thenReturn(Optional.of(stored(
                        EXPIRES,
                        offer("ign-001", "1000.00", "USD"),
                        offerWithToken("ign-002", "1100.00", "marker-token"))));
    }

    @Test
    void anOfferWithATokenAndNoLinkSaysThatItsLinkCanBeAskedForAndNeverShowsTheToken() {
        String withToken = new OfferId(Provider.IGNAV, "ign-002", FINGERPRINT).text();

        Offer shown = getOffer.get(query(withToken, "USD", ONE_ADULT));

        assertThat(shown.bookingLinkOnRequest()).isTrue();
        assertThat(shown.bookingLink()).isNull();
        assertThat(shown.toString()).doesNotContain("marker-token");
        assertThat(getOffer.get(query(ID, "USD", ONE_ADULT)).bookingLinkOnRequest())
                .isFalse();
    }

    @Test
    void pricesTheStoredOfferInTheAskedCurrencyUnderTheSameId() {
        Offer shown = getOffer.get(query(ID, "COP", ONE_ADULT));

        assertThat(shown.offerId().text()).isEqualTo(ID);
        assertThat(shown.price().amountAsString()).isEqualTo("4000000");
        assertThat(shown.approximatePrice()).isTrue();
    }

    @Test
    void anOfferWhoseSearchIsNoLongerStoredIsGone() {
        when(results.read(any(), any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> getOffer.get(query(ID, "USD", ONE_ADULT))).isInstanceOf(OfferGoneException.class);
    }

    @Test
    void anOfferThatIsNotInItsStoredSearchIsGone() {
        String other = new OfferId(Provider.IGNAV, "ign-999", FINGERPRINT).text();

        assertThatThrownBy(() -> getOffer.get(query(other, "USD", ONE_ADULT))).isInstanceOf(OfferGoneException.class);
    }

    @Test
    void anOfferAskedForOtherPassengersIsGone() {
        PassengerCounts two = new PassengerCounts(2, 0, 0);

        assertThatThrownBy(() -> getOffer.get(query(ID, "USD", two))).isInstanceOf(OfferGoneException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"stub_ign-001", "", "%00"})
    void textThatIsNotAnOfferIdIsNotFoundAndNothingIsRead(String text) {
        assertThatThrownBy(() -> getOffer.get(query(text, "USD", ONE_ADULT)))
                .isInstanceOf(OfferNotFoundException.class)
                .hasMessageNotContaining("stub_ign-001");
        verifyNoInteractions(results);
    }

    @Test
    void anOfferOfAProviderThatIsNotActiveOrHasNoSearchIsNotFound() {
        String inactive = new OfferId(Provider.SERPAPI, "x", FINGERPRINT).text();
        String withoutSearch = new OfferId(Provider.IGNAV, "ign-001", null).text();

        assertThatThrownBy(() -> getOffer.get(query(inactive, "USD", ONE_ADULT)))
                .isInstanceOf(OfferNotFoundException.class);
        assertThatThrownBy(() -> getOffer.get(query(withoutSearch, "USD", ONE_ADULT)))
                .isInstanceOf(OfferNotFoundException.class);
    }

    @Test
    void theStoredSearchOfTheProviderInTheIdIsRead() {
        FakeSite serpApi = new FakeSite(FakeSite.serpApi());
        GetOffer several = new GetOffer(List.of(ignav.site(), serpApi.site(), air.site()), results, () -> RATES);
        String fingerprint = new SearchKey(Provider.SERPAPI, TestData.REQUEST).fingerprint();
        when(results.read(Provider.SERPAPI, fingerprint))
                .thenReturn(Optional.of(stored(EXPIRES, offer("serp-001", "980.00", "USD"))));
        String id = new OfferId(Provider.SERPAPI, "serp-001", fingerprint).text();

        Offer shown = several.get(query(id, "USD", ONE_ADULT));

        assertThat(shown.provider()).isEqualTo(Provider.SERPAPI);
        assertThat(shown.price().amountAsString()).isEqualTo("980.00");
        assertThat(ignav.events).isEmpty();
        assertThat(serpApi.events).isEmpty();
    }

    // ---- SkyRoute Air is never stored, so it is asked (BR8.1, BR8.2)

    @Test
    void anOfferOfSkyRouteAirIsAskedLiveOnceWithTheSamePassengersAndWithoutTheStore() {
        air.provider.liveCheck = LiveCheck.found(rawOffer("FL-7", "1200.00", "USD"));

        Offer shown = getOffer.get(query(LIVE_ID, "EUR", new PassengerCounts(2, 1, null)));

        assertThat(shown.offerId().text()).isEqualTo(LIVE_ID);
        assertThat(shown.price().amountAsString()).isEqualTo("1080.00");
        assertThat(shown.approximatePrice()).isTrue();
        assertThat(shown.bookingLinkOnRequest()).isFalse();
        assertThat(air.events).containsExactly("place", "live check", "place closed");
        assertThat(air.provider.liveQuestion).isEqualTo("FL-7 " + new Passengers(2, 1, 0));
        assertThat(air.provider.limits).containsExactly(FakeSite.BUDGET);
        assertThat(air.provider.authorizations).singleElement().isInstanceOf(UnmeteredCall.class);
        verifyNoInteractions(results);
    }

    @Test
    void anOfferThatSkyRouteAirNoLongerSellsIsGone() {
        air.provider.liveCheck = LiveCheck.gone();

        assertThatThrownBy(() -> getOffer.get(query(LIVE_ID, "USD", ONE_ADULT))).isInstanceOf(OfferGoneException.class);
        assertThat(air.events).endsWith("place closed");
    }

    @Test
    void aLiveCheckThatFailedHasNoProviderAvailableAndIsNotRepeated() {
        air.provider.liveCheck = LiveCheck.failed();

        assertThatThrownBy(() -> getOffer.get(query(LIVE_ID, "USD", ONE_ADULT)))
                .isInstanceOf(NoProviderAvailableException.class);
        assertThat(air.events).containsExactly("place", "live check", "place closed");
    }

    @Test
    void anAnswerThatCannotBeUsedIsAFailureToo() {
        for (RawOffer unusable : List.of(rawOffer("FL-7", "0", "USD"), rawOffer("FL-8", "1200.00", "USD"))) {
            air.provider.liveCheck = LiveCheck.found(unusable);

            assertThatThrownBy(() -> getOffer.get(query(LIVE_ID, "USD", ONE_ADULT)))
                    .as(unusable.toString())
                    .isInstanceOf(NoProviderAvailableException.class);
        }
    }

    @Test
    void withoutAFreePlaceALiveOfferIsNotAsked() {
        air.provider.full = true;

        assertThatThrownBy(() -> getOffer.get(query(LIVE_ID, "USD", ONE_ADULT)))
                .isInstanceOf(NoProviderAvailableException.class);
        assertThat(air.events).containsExactly("place");
    }

    @Test
    void aWrongIdOrASiteThatIsSwitchedOffIsNotFoundWithoutACall() {
        String withASearch = new OfferId(Provider.SKYROUTE_AIR, "FL-7", FINGERPRINT).text();
        String unsafe = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString("SKYROUTE_AIR..../holds".getBytes(StandardCharsets.US_ASCII));
        GetOffer withoutAir = new GetOffer(List.of(ignav.site()), results, () -> RATES);

        for (String id : List.of(withASearch, unsafe)) {
            assertThatThrownBy(() -> getOffer.get(query(id, "USD", ONE_ADULT)))
                    .isInstanceOf(OfferNotFoundException.class);
        }
        assertThatThrownBy(() -> withoutAir.get(query(LIVE_ID, "USD", ONE_ADULT)))
                .isInstanceOf(OfferNotFoundException.class);
        assertThat(air.events).isEmpty();
    }

    @Test
    void theLiveCheckNeitherAsksNorTellsTheCircuit() {
        air.circuit.open = true;
        air.provider.liveCheck = LiveCheck.found(rawOffer("FL-7", "1200.00", "USD"));

        assertThat(getOffer.get(query(LIVE_ID, "USD", ONE_ADULT)).provider()).isEqualTo(Provider.SKYROUTE_AIR);
        assertThat(air.events).noneMatch(event -> event.contains("circuit") || event.contains("pass"));
    }

    @Test
    void withTheStoreDownItIsUnavailableAndNotGone() {
        when(results.read(any(), any())).thenThrow(new StoreUnavailableException("down", null));

        assertThatThrownBy(() -> getOffer.get(query(ID, "USD", ONE_ADULT)))
                .isInstanceOf(StoreUnavailableException.class);
    }

    @Test
    void invalidParametersAreAllReportedUnderTheirQueryNames() {
        InvalidRequestException invalid = catchThrowableOfType(
                InvalidRequestException.class,
                () -> getOffer.get(new GetOffer.Query(ID, "GBP", new PassengerCounts(0, 0, 1), Set.of("children"))));

        assertThat(invalid.errors())
                .extracting(FieldError::field)
                .containsExactlyInAnyOrder("currency", "adults", "children");
        verifyNoInteractions(results);
    }

    private static GetOffer.Query query(String id, String currency, PassengerCounts passengers) {
        return new GetOffer.Query(id, currency, passengers, Set.of());
    }
}
