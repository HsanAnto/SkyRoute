package com.skyroute.search.application;

import static com.skyroute.search.domain.TestData.RATES;
import static com.skyroute.search.domain.TestData.offer;
import static com.skyroute.search.domain.TestData.rawOffer;
import static com.skyroute.search.domain.TestData.rawOfferWithToken;
import static com.skyroute.search.domain.TestData.stored;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.skyroute.search.domain.BookingToken;
import com.skyroute.search.domain.InvalidRequestException;
import com.skyroute.search.domain.LeftOutReason;
import com.skyroute.search.domain.Offer;
import com.skyroute.search.domain.PassengerCounts;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderOutcome;
import com.skyroute.search.domain.ProviderProfile;
import com.skyroute.search.domain.ProviderStatus;
import com.skyroute.search.domain.QuotaPeriods;
import com.skyroute.search.domain.SearchRequest;
import com.skyroute.search.domain.SearchRequestValidator;
import com.skyroute.search.domain.SearchRequestValidator.Input;
import com.skyroute.search.domain.SearchResult;
import com.skyroute.search.domain.SearchStatus;
import com.skyroute.search.domain.StoredResult;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** WF2 with fake ports: what happens, in which order, and what is never done. */
class SearchFlightsTest {

    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final Input VALID = input("USD");
    private static final ProviderAnswer SIMULATED =
            ProviderAnswer.success(CallResult.SIMULATED, List.of(rawOffer("ign-001", "1000.00", "USD")));
    private static final ProviderAnswer WITH_TOKEN = ProviderAnswer.success(
            CallResult.SIMULATED, List.of(rawOfferWithToken("ign-001", "1000.00", "marker-token")));

    private final List<String> events = new ArrayList<>();
    private final FakeProvider provider = new FakeProvider();
    private final FakeResults results = new FakeResults();
    private final FakeQuota quota = new FakeQuota();
    private final FakeMetrics metrics = new FakeMetrics();

    private SearchFlights search = searchWith(profile(Duration.ofMinutes(30), 1000));

    @Test
    void aStoredResultAnswersBeforeTheQuotaAndWithoutACall() {
        results.stored = stored(NOW.plusSeconds(60), offer("ign-001", "1000.00", "USD"));
        quota.reachedLimit = QuotaLimit.LIFETIME;

        SearchResult result = search.search(VALID);

        assertThat(result.status()).isEqualTo(SearchStatus.COMPLETE);
        assertThat(onlyOutcome(result))
                .returns(ProviderStatus.OK, ProviderOutcome::status)
                .returns(true, ProviderOutcome::fromCache)
                .returns(1, ProviderOutcome::offers);
        assertThat(events).containsExactly("read", "outcome OK");
        assertThat(metrics.cacheReads).containsExactly(CacheRead.HIT);
        assertThat(metrics.observed).containsExactly("fromCache=true OK");
    }

    @Test
    void withoutAStoredResultItReservesCallsSettlesAndStores() {
        SearchResult result = search.search(VALID);

        assertThat(result.searchId()).startsWith("id-").isNotEqualTo(results.lastStored.storingId());
        assertThat(result.status()).isEqualTo(SearchStatus.COMPLETE);
        assertThat(result.offers())
                .extracting(offer -> offer.offerId().providerOfferId())
                .containsExactly("ign-001");
        assertThat(onlyOutcome(result).fromCache()).isFalse();
        assertThat(events)
                .containsExactly(
                        "read", "slot", "reserve", "call", "slot closed", "settle SIMULATED", "store 1", "outcome OK");
        assertThat(provider.authorization).isEqualTo(new Reservation(Provider.IGNAV, QuotaPeriods.at(NOW)));
        assertThat(quota.settled).isEqualTo(provider.authorization);
        assertThat(metrics.cacheReads).containsExactly(CacheRead.MISS);
    }

    @Test
    void everyStoringHasItsOwnIdAndKnowsItsEnd() {
        search.search(VALID);
        StoredResult first = results.lastStored;
        search.search(VALID);

        assertThat(first.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(30)));
        assertThat(results.lastStored.storingId()).isNotEqualTo(first.storingId());
    }

    @Test
    void theTokenIsStoredAndTheTravelerOnlySeesThatTheLinkCanBeAskedFor() {
        provider.answer = WITH_TOKEN;

        Offer shown = search.search(VALID).offers().getFirst();

        assertThat(results.lastStored.offers().getFirst().bookingToken().value())
                .isEqualTo("marker-token");
        assertThat(shown.bookingLinkOnRequest()).isTrue();
        assertThat(shown.toString()).doesNotContain("marker-token");

        results.stored = results.lastStored;
        assertThat(search.search(VALID).offers().getFirst().bookingLinkOnRequest())
                .as("from the stored search")
                .isTrue();
    }

    @Test
    void anOfferWithALinkDoesNotOfferToAskForIt() {
        Offer shown = search.search(VALID).offers().getFirst();

        assertThat(shown.bookingLink()).isNotNull();
        assertThat(shown.bookingLinkOnRequest()).isFalse();
    }

    @Test
    void aSearchThatIsNotStoredOffersNoLinkBecauseAPressWouldAnswerGone() {
        provider.answer = WITH_TOKEN;

        results.storeFails = true;
        assertThat(search.search(VALID).offers())
                .extracting(Offer::bookingLinkOnRequest)
                .containsExactly(false);

        results.storeFails = false;
        results.tooLarge = true;
        assertThat(search.search(VALID).offers())
                .extracting(Offer::bookingLinkOnRequest)
                .containsExactly(false);

        search = searchWith(profile(null, 1000));
        assertThat(search.search(VALID).offers())
                .extracting(Offer::bookingLinkOnRequest)
                .containsExactly(false);
    }

    @ParameterizedTest
    @EnumSource(QuotaLimit.class)
    void aReachedLimitGivesPartialWithNoOffersAndNoCall(QuotaLimit limit) {
        quota.reachedLimit = limit;

        SearchResult result = search.search(VALID);

        assertThat(result.status()).isEqualTo(SearchStatus.PARTIAL);
        assertThat(result.offers()).isEmpty();
        assertThat(onlyOutcome(result).status()).isEqualTo(ProviderStatus.SKIPPED_QUOTA);
        assertThat(events).containsExactly("read", "slot", "reserve", "slot closed", "outcome SKIPPED_QUOTA");
    }

    @Test
    void withTheStoreDownItMakesNoCallAndNoProviderIsAvailable() {
        results.down = true;
        quota.down = true;

        assertThatThrownBy(() -> search.search(VALID)).isInstanceOf(NoProviderAvailableException.class);

        assertThat(events).containsExactly("read", "slot", "reserve", "slot closed", "outcome ERROR");
        assertThat(metrics.cacheReads).containsExactly(CacheRead.ERROR);
        assertThat(metrics.report.reason()).isEqualTo(OutcomeReason.STORE_UNAVAILABLE);
    }

    @Test
    void aFailedReadAloneCountsAsNotStoredAndTheSearchGoesOn() {
        results.down = true;

        assertThat(search.search(VALID).status()).isEqualTo(SearchStatus.COMPLETE);
        assertThat(events).contains("reserve", "call");
    }

    @ParameterizedTest
    @CsvSource({
        "NEVER_SENT, ERROR,   NOT_REACHABLE",
        "FAILED,     TIMEOUT, TIMEOUT",
        "FAILED,     ERROR,   CONNECTION_LOST",
        "FAILED,     ERROR,   ERROR_ANSWER",
        "FAILED,     ERROR,   TOO_LARGE",
        "UNCERTAIN,  ERROR,   UNREADABLE",
        "UNCERTAIN,  ERROR,   OTHER_PROVIDER"
    })
    void aFailedCallIsSettledByItsResultAndNeverStored(CallResult result, ProviderStatus status, OutcomeReason reason) {
        provider.answer = ProviderAnswer.failure(result, status, reason);

        assertThatThrownBy(() -> search.search(VALID)).isInstanceOf(NoProviderAvailableException.class);

        assertThat(events)
                .containsExactly(
                        "read", "slot", "reserve", "call", "slot closed", "settle " + result, "outcome " + status);
        assertThat(metrics.report.reason()).isEqualTo(reason);
        assertThat(metrics.observed).containsExactly("fromCache=false " + status);
    }

    @ParameterizedTest
    @EnumSource(
            value = CallResult.class,
            names = {"SUCCESSFUL_REAL", "SIMULATED", "UNCERTAIN"})
    void aSuccessIsSettledByWhatTheAdapterSaidAboutTheCall(CallResult result) {
        provider.answer = ProviderAnswer.success(result, SIMULATED.offers());

        assertThat(search.search(VALID).status()).isEqualTo(SearchStatus.COMPLETE);
        assertThat(events).contains("settle " + result, "store 1");
    }

    @Test
    void aBadOfferIsLeftOutAndOnlyTheUsableOnesAreStoredAndCounted() {
        provider.answer = ProviderAnswer.success(
                CallResult.SIMULATED, List.of(rawOffer("bad", "0", "USD"), rawOffer("good", "10.00", "USD")));

        SearchResult result = search.search(VALID);

        assertThat(onlyOutcome(result).offers()).isEqualTo(1);
        assertThat(events).contains("store 1");
        assertThat(metrics.report.leftOut()).containsExactly(Map.entry(LeftOutReason.PRICE, 1));
    }

    @Test
    void offersWithNoneUsableIsAnErrorThatKeepsARealCall() {
        provider.answer = ProviderAnswer.success(CallResult.SUCCESSFUL_REAL, List.of(rawOffer("bad", "0", "USD")));

        assertThatThrownBy(() -> search.search(VALID)).isInstanceOf(NoProviderAvailableException.class);

        assertThat(events).contains("settle SUCCESSFUL_REAL", "outcome ERROR").doesNotContain("store 0");
        assertThat(metrics.report.reason()).isEqualTo(OutcomeReason.NO_USABLE_OFFER);
    }

    @Test
    void noFlightsIsACompleteAnswerAndIsStored() {
        provider.answer = ProviderAnswer.success(CallResult.SIMULATED, List.of());

        SearchResult result = search.search(VALID);

        assertThat(result.status()).isEqualTo(SearchStatus.COMPLETE);
        assertThat(result.offers()).isEmpty();
        assertThat(events).contains("store 0");
    }

    @Test
    void aFailedSettleOrStoreStillReturnsTheOffers() {
        quota.settleFails = true;
        results.storeFails = true;

        assertThat(search.search(VALID).offers()).hasSize(1);
        assertThat(events).endsWith("outcome OK");
    }

    @Test
    void whenEveryCallPlaceIsTakenItReservesNothing() {
        provider.full = true;

        assertThatThrownBy(() -> search.search(VALID)).isInstanceOf(NoProviderAvailableException.class);

        assertThat(events).containsExactly("read", "slot", "outcome ERROR");
        assertThat(metrics.report.reason()).isEqualTo(OutcomeReason.TOO_MANY_CALLS);
    }

    @Test
    void anInvalidRequestTouchesNothing() {
        assertThatThrownBy(() -> search.search(input("GBP"))).isInstanceOf(InvalidRequestException.class);

        assertThat(events).isEmpty();
    }

    @Test
    void aProviderWithoutLimitsAndStorageIsAskedLiveWithoutAReservation() {
        search = searchWith(profile(null, null));

        assertThat(search.search(VALID).status()).isEqualTo(SearchStatus.COMPLETE);

        assertThat(events).containsExactly("slot", "call", "slot closed", "outcome OK");
        assertThat(provider.authorization).isInstanceOf(UnmeteredCall.class);
    }

    @Test
    void aCallToAMeteredProviderCannotBeMadeWithoutAReservation() {
        ProviderProfile metered = profile(null, 1000);

        assertThatThrownBy(() -> new UnmeteredCall(metered)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void offersArePricedInTheRequestedCurrencyAndOrdered() {
        provider.answer = ProviderAnswer.success(
                CallResult.SIMULATED,
                List.of(rawOffer("b", "20.00", "USD"), rawOffer("a", "10.00", "USD"), rawOffer("c", "9.00", "EUR")));

        SearchResult result = search.search(input("EUR"));

        assertThat(result.offers())
                .extracting(offer -> offer.price().amountAsString())
                .containsExactly("9.00", "9.00", "18.00");
        assertThat(result.offers()).filteredOn(Offer::approximatePrice).hasSize(2);
        assertThat(results.lastStored.offers())
                .extracting(offer -> offer.price().currency())
                .containsExactly("USD", "USD", "EUR");
    }

    @Test
    void theOutcomeCarriesTheTimeItTook() {
        assertThat(onlyOutcome(search.search(VALID)).latencyMs()).isEqualTo(250);
        assertThat(metrics.report.outcome().latencyMs()).isEqualTo(250);
    }

    private static ProviderOutcome onlyOutcome(SearchResult result) {
        assertThat(result.providers()).hasSize(1);
        return result.providers().getFirst();
    }

    private SearchFlights searchWith(ProviderProfile profile) {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        long[] nanos = {0};
        int[] ids = {0};
        return new SearchFlights(
                profile,
                new SearchRequestValidator(Set.of("BOG", "MAD")::contains, clock),
                provider,
                results,
                quota,
                () -> RATES,
                metrics,
                clock,
                () -> nanos[0] += 250_000_000L,
                () -> "id-" + ++ids[0]);
    }

    private static ProviderProfile profile(Duration cacheDuration, Integer lifetime) {
        return new ProviderProfile(
                Provider.IGNAV, Duration.ofSeconds(3), cacheDuration, lifetime, null, null, null, 90);
    }

    private static Input input(String currency) {
        return new Input(
                "BOG", "MAD", "2027-01-21", null, new PassengerCounts(1, null, null), "ECONOMY", currency, Set.of());
    }

    private final class FakeProvider implements ProviderSearchPort {

        private ProviderAnswer answer = SIMULATED;
        private boolean full;
        private CallAuthorization authorization;

        @Override
        public Optional<CallPlace> takePlace() {
            events.add("slot");
            if (full) {
                return Optional.empty();
            }
            return Optional.of(new CallPlace() {
                @Override
                public ProviderAnswer search(SearchRequest request, CallAuthorization given) {
                    events.add("call");
                    authorization = given;
                    return answer;
                }

                @Override
                public LinkLookup bookingLink(BookingToken token, int slices, CallAuthorization given) {
                    throw new AssertionError("a search never looks a link up");
                }

                @Override
                public void close() {
                    events.add("slot closed");
                }
            });
        }
    }

    private final class FakeResults implements StoredResultsPort {

        private StoredResult stored;
        private StoredResult lastStored;
        private boolean down;
        private boolean storeFails;
        private boolean tooLarge;

        @Override
        public Optional<StoredResult> read(Provider provider, String fingerprint) {
            events.add("read");
            if (down) {
                throw new StoreUnavailableException("down", null);
            }
            return Optional.ofNullable(stored);
        }

        @Override
        public CompletableFuture<Boolean> store(Provider provider, String fingerprint, StoredResult result) {
            events.add("store " + result.offers().size());
            lastStored = result;
            return storeFails
                    ? CompletableFuture.failedFuture(new StoreUnavailableException("down", null))
                    : CompletableFuture.completedFuture(!tooLarge);
        }
    }

    private final class FakeQuota implements QuotaPort {

        private QuotaLimit reachedLimit;
        private boolean down;
        private boolean settleFails;
        private Reservation settled;

        @Override
        public QuotaDecision reserve(ProviderProfile profile, QuotaPeriods periods) {
            events.add("reserve");
            if (down) {
                throw new StoreUnavailableException("down", null);
            }
            return reachedLimit == null
                    ? QuotaDecision.reserved(new Reservation(profile.provider(), periods))
                    : QuotaDecision.refused(reachedLimit);
        }

        @Override
        public CompletableFuture<Void> settle(Reservation reservation, CallResult result) {
            events.add("settle " + result);
            settled = reservation;
            return settleFails
                    ? CompletableFuture.failedFuture(new StoreUnavailableException("down", null))
                    : CompletableFuture.completedFuture(null);
        }
    }

    private final class FakeMetrics implements SearchMetricsPort {

        private final List<CacheRead> cacheReads = new ArrayList<>();
        private final List<String> observed = new ArrayList<>();
        private OutcomeReport report;

        @Override
        public void cacheRead(Provider provider, CacheRead result) {
            cacheReads.add(result);
        }

        @Override
        public ProviderRun observe(Provider provider, boolean fromCache, Supplier<ProviderRun> run) {
            ProviderRun result = run.get();
            observed.add("fromCache=" + fromCache + " " + result.status());
            return result;
        }

        @Override
        public void outcome(OutcomeReport outcomeReport) {
            events.add("outcome " + outcomeReport.outcome().status());
            report = outcomeReport;
        }
    }
}
