package com.skyroute.search.application;

import static com.skyroute.search.domain.TestData.RATES;
import static com.skyroute.search.domain.TestData.offer;
import static com.skyroute.search.domain.TestData.offerWithToken;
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
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderProfile;
import com.skyroute.search.domain.SearchKey;
import com.skyroute.search.domain.TestData;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** WF3: offer details come from the stored search, with no provider call. */
class GetOfferTest {

    private static final String FINGERPRINT = new SearchKey(Provider.IGNAV, TestData.REQUEST).fingerprint();
    private static final String ID = new OfferId(Provider.IGNAV, "ign-001", FINGERPRINT).text();
    private static final PassengerCounts ONE_ADULT = new PassengerCounts(1, null, null);
    private static final Instant EXPIRES = Instant.parse("2026-12-22T10:30:00Z");

    private final StoredResultsPort results = mock(StoredResultsPort.class);
    private final GetOffer getOffer = new GetOffer(
            new ProviderProfile(
                    Provider.IGNAV, Duration.ofSeconds(3), Duration.ofMinutes(30), 1000, 0, null, 30, 30, 90),
            results,
            () -> RATES);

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
