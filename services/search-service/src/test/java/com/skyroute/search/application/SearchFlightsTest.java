package com.skyroute.search.application;

import static com.skyroute.search.application.FakeSite.NOW;
import static com.skyroute.search.application.FakeSite.SERVER_ERROR;
import static com.skyroute.search.domain.TestData.RATES;
import static com.skyroute.search.domain.TestData.offer;
import static com.skyroute.search.domain.TestData.rawOffer;
import static com.skyroute.search.domain.TestData.rawOfferWithToken;
import static com.skyroute.search.domain.TestData.stored;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.skyroute.search.application.SearchMetricsPort.OutcomeReport;
import com.skyroute.search.domain.BestWeights;
import com.skyroute.search.domain.InvalidRequestException;
import com.skyroute.search.domain.LeftOutReason;
import com.skyroute.search.domain.Offer;
import com.skyroute.search.domain.OtherSite;
import com.skyroute.search.domain.PassengerCounts;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderOutcome;
import com.skyroute.search.domain.ProviderStatus;
import com.skyroute.search.domain.RawOffer;
import com.skyroute.search.domain.SearchRequestValidator;
import com.skyroute.search.domain.SearchRequestValidator.Input;
import com.skyroute.search.domain.SearchResult;
import com.skyroute.search.domain.SearchStatus;
import com.skyroute.search.domain.ShownOffers;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** WF1 with three sites on fake ports; {@link AskSiteTest} covers what happens inside the part of one site. */
class SearchFlightsTest {

    private static final Input VALID = input("USD");
    private static final String SHARED = "IB6586@2027-01-21T15:35";

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final FakeSite ignav = new FakeSite(FakeSite.ignav());
    private final FakeSite serpApi = new FakeSite(FakeSite.serpApi());
    private final FakeSite air = new FakeSite(FakeSite.skyRouteAir());
    private final List<FakeSite> all = List.of(ignav, serpApi, air);

    @AfterEach
    void stop() {
        executor.shutdownNow();
    }

    // ---- asking the sites

    @Test
    void asksTheThreeSitesAtTheSameTime() {
        // Every call waits for the other two, so asking one after another would never end.
        CyclicBarrier together = new CyclicBarrier(3);
        all.forEach(site -> site.duringTheCall = () -> await(together));

        assertThat(search(VALID).status()).isEqualTo(SearchStatus.COMPLETE);
    }

    @Test
    void theAnswerDoesNotDependOnWhichSiteEndsFirst() {
        List<SearchResult> answers = new ArrayList<>();
        for (List<Integer> order : List.of(List.of(0, 1, 2), List.of(2, 1, 0), List.of(1, 2, 0), List.of(2, 0, 1))) {
            List<FakeSite> sites = Stream.of(FakeSite.ignav(), FakeSite.serpApi(), FakeSite.skyRouteAir())
                    .map(FakeSite::new)
                    .toList();
            sites.get(0).reply(success(flight("a", "10", SHARED), flight("b", "11", "IB1@2027-01-21T08:00")));
            sites.get(1).reply(success(flight("c", "10", SHARED), flight("d", "11", "IB1@2027-01-21T08:00")));
            sites.get(2).reply(success(flight("e", "10", "SR1@2027-01-21T15:35")));
            endInOrder(order.stream().map(sites::get).toList());

            answers.add(flights(sites).search(VALID));
        }

        assertThat(answers.getFirst().offers()).hasSize(3);
        assertThat(answers).allSatisfy(answer -> assertThat(answer).isEqualTo(answers.getFirst()));
    }

    @Test
    void oneEntryForEachSiteInTheFixedOrderWhateverTheOrderOfTheSettings() {
        SearchResult result = flights(List.of(air, serpApi, ignav)).search(VALID);

        assertThat(result.providers())
                .extracting(ProviderOutcome::provider)
                .containsExactly(Provider.IGNAV, Provider.SERPAPI, Provider.SKYROUTE_AIR);
    }

    @Test
    void aSiteThatIsSwitchedOffIsNeitherAskedNorListed() {
        SearchResult result = flights(List.of(ignav)).search(VALID);

        assertThat(result.status()).isEqualTo(SearchStatus.COMPLETE);
        assertThat(result.providers()).extracting(ProviderOutcome::provider).containsExactly(Provider.IGNAV);
        assertThat(serpApi.events).isEmpty();
    }

    @Test
    void anUnexpectedErrorInOnePartIsAnErrorOfThatSiteOnly() {
        serpApi.failAt("reserve");

        SearchResult result = search(VALID);

        assertThat(result.status()).isEqualTo(SearchStatus.PARTIAL);
        assertThat(statuses(result)).containsExactly(ProviderStatus.OK, ProviderStatus.ERROR, ProviderStatus.OK);
        assertThat(result.offers()).isNotEmpty();
        assertThat(serpApi.metrics.unexpected).hasSize(1);
        assertThat(report(Provider.SERPAPI).reason()).isEqualTo(OutcomeReason.UNEXPECTED);
    }

    @Test
    void alsoAnErrorThatIsNoExceptionStaysInItsPart() {
        air.duringTheCall = () -> {
            throw new StackOverflowError("a bug");
        };

        assertThat(statuses(search(VALID))).containsExactly(ProviderStatus.OK, ProviderStatus.OK, ProviderStatus.ERROR);
    }

    @Test
    void anInvalidRequestTouchesNothing() {
        assertThatThrownBy(() -> search(input("GBP"))).isInstanceOf(InvalidRequestException.class);

        assertThat(all).allSatisfy(site -> assertThat(site.events).isEmpty());
    }

    // ---- the status

    @Test
    void sitesWithNoFlightsAreACompleteAnswerWithoutOffersAndTags() {
        all.forEach(site -> site.reply(success()));

        SearchResult result = search(VALID);

        assertThat(result.status()).isEqualTo(SearchStatus.COMPLETE);
        assertThat(result.offers()).isEmpty();
        assertThat(result.tags()).isNull();
    }

    @Test
    void theOffersOfTheSitesThatAnsweredComeBackWithAPartialStatus() {
        ignav.circuit.open = true;
        serpApi.quota.reachedLimit = QuotaLimit.MONTH;

        SearchResult result = search(VALID);

        assertThat(result.status()).isEqualTo(SearchStatus.PARTIAL);
        assertThat(statuses(result))
                .containsExactly(ProviderStatus.CIRCUIT_OPEN, ProviderStatus.SKIPPED_QUOTA, ProviderStatus.OK);
        assertThat(result.offers()).hasSize(1);
        assertThat(result.tags()).isNotNull();
    }

    @Test
    void withTheStoreDownOnlySkyRouteAirIsAsked() {
        List.of(ignav, serpApi).forEach(site -> {
            site.results.down = true;
            site.quota.down = true;
        });

        SearchResult result = search(VALID);

        assertThat(result.status()).isEqualTo(SearchStatus.PARTIAL);
        assertThat(statuses(result)).containsExactly(ProviderStatus.ERROR, ProviderStatus.ERROR, ProviderStatus.OK);
        assertThat(ignav.events).doesNotContain("call");
        assertThat(serpApi.events).doesNotContain("call");
    }

    @Test
    void everySiteSkippedForItsAllowanceIsPartialWithoutOffers() {
        List<FakeSite> limited = List.of(ignav, serpApi);
        limited.forEach(site -> site.quota.reachedLimit = QuotaLimit.DAY);

        SearchResult result = flights(limited).search(VALID);

        assertThat(result.status()).isEqualTo(SearchStatus.PARTIAL);
        assertThat(result.offers()).isEmpty();
        assertThat(result.tags()).isNull();
    }

    @Test
    void withNoAnswerAtAllNoProviderIsAvailableAndEveryOutcomeIsStillMeasured() {
        ignav.reply(ProviderAnswer.failure(CallResult.UNCERTAIN, ProviderStatus.TIMEOUT, OutcomeReason.TIMEOUT));
        serpApi.quota.reachedLimit = QuotaLimit.DAY;
        air.reply(SERVER_ERROR).reply(SERVER_ERROR);

        assertThatThrownBy(() -> search(VALID))
                .isInstanceOfSatisfying(
                        NoProviderAvailableException.class,
                        none -> assertThat(none.summary())
                                .hasValueSatisfying(
                                        summary -> assertThat(summary.text()).isEqualTo("ONE_WAY;LIVE")));

        assertThat(all.getFirst().metrics.reports)
                .extracting(report -> report.outcome().status() + " " + report.attempts())
                .containsExactly("TIMEOUT 1", "SKIPPED_QUOTA 0", "ERROR 2");
    }

    @Test
    void theSummarySaysStoredOnlyWhenEverySiteThatIsStoredAnsweredFromItsStore() {
        ignav.results.stored = stored(NOW.plusSeconds(60), offer("ign-001", "1000.00", "USD"));
        assertThat(search(VALID).summary().text()).isEqualTo("ONE_WAY;LIVE");

        serpApi.results.stored = ignav.results.stored;
        assertThat(search(VALID).summary().text())
                .as("SkyRoute Air is always asked and does not count")
                .isEqualTo("ONE_WAY;STORED");
    }

    // ---- the offers

    @Test
    void theSameFlightIsOneCardWithTheOtherSiteAndBothSitesCountTheirOffer() {
        ignav.reply(success(flight("ign", "1000", SHARED), flight("ign-2", "900", "AV26@2027-01-21T19:05")));
        serpApi.reply(success(flight("serp", "980", SHARED), flight("serp-dear", "1200", SHARED)));
        air.reply(success(flight("air", "2000", "SR1@2027-01-21T10:00")));

        SearchResult result = search(VALID);

        assertThat(ids(result)).containsExactly("ign-2", "serp", "air");
        assertThat(result.offers().get(1).alsoAvailableAt())
                .extracting(OtherSite::provider)
                .containsExactly(Provider.IGNAV);
        assertThat(result.providers()).extracting(ProviderOutcome::offers).containsExactly(2, 1, 1);
        assertThat(report(Provider.SERPAPI).leftOut()).containsExactly(Map.entry(LeftOutReason.SAME_FLIGHT, 1));
        assertThat(report(Provider.IGNAV).leftOut()).isEmpty();
    }

    @Test
    void theFirstOfferIsTaggedBestAndTheOthersByPriceAndTime() {
        ignav.reply(success(
                new RawOffer(
                        "cheap",
                        "700",
                        "USD",
                        "REDIRECT",
                        null,
                        null,
                        List.of(ShownOffers.slice(1500, "IB1@2027-01-21T08:00", "IB2@2027-01-21T18:00"))),
                flight("best", "800", "IB4@2027-01-21T08:00")));
        serpApi.reply(success(new RawOffer(
                "fast",
                "2000",
                "USD",
                "REDIRECT",
                null,
                null,
                List.of(ShownOffers.slice(600, "IB3@2027-01-21T08:00")))));
        air.reply(success());

        SearchResult result = search(VALID);

        assertThat(ids(result).getFirst()).isEqualTo("best");
        assertThat(result.tags().best()).isEqualTo(result.offers().getFirst().offerId());
        assertThat(result.tags().cheapest().providerOfferId()).isEqualTo("cheap");
        assertThat(result.tags().fastest().providerOfferId()).isEqualTo("fast");
    }

    @Test
    void offersArePricedInTheRequestedCurrencyAndOrdered() {
        ignav.reply(
                success(flight("b", "20.00", "IB1@2027-01-21T08:00"), flight("a", "10.00", "IB2@2027-01-21T08:00")));
        serpApi.reply(success(new RawOffer(
                "c", "9.10", "EUR", "REDIRECT", null, null, List.of(ShownOffers.slice(645, "IB3@2027-01-21T08:00")))));
        air.reply(success());

        SearchResult result = search(input("EUR"));

        assertThat(result.offers())
                .extracting(offer -> offer.price().amountAsString())
                .containsExactly("9.00", "9.10", "18.00");
        assertThat(result.offers()).filteredOn(Offer::approximatePrice).hasSize(2);
        assertThat(serpApi.results.lastStored.offers())
                .extracting(offer -> offer.price().currency())
                .containsExactly("EUR");
    }

    @Test
    void aStoredSiteCountsItsOffersToo() {
        ignav.results.stored = stored(NOW.plusSeconds(60), offer("ign-001", "1000.00", "USD"));

        assertThat(search(VALID).providers().getFirst())
                .returns(ProviderStatus.OK, ProviderOutcome::status)
                .returns(true, ProviderOutcome::fromCache)
                .returns(1, ProviderOutcome::offers);
    }

    @Test
    void theOffersThatCannotBeUsedAreReported() {
        ignav.reply(success(rawOffer("bad", "0", "USD"), rawOffer("good", "10.00", "USD")));

        SearchResult result = search(VALID);

        assertThat(result.providers().getFirst().offers()).isEqualTo(1);
        assertThat(report(Provider.IGNAV).leftOut()).containsExactly(Map.entry(LeftOutReason.PRICE, 1));
        assertThat(report(Provider.IGNAV).received()).isEqualTo(2);
    }

    @Test
    void offersWhoseFlightsCannotBeComparedAreCountedForTheirSite() {
        ignav.reply(success(flight("odd", "10", "IB65-86@2027-01-21T15:35"), flight("usual", "20", SHARED)));

        search(VALID);

        assertThat(report(Provider.IGNAV).notGrouped()).isEqualTo(1);
        assertThat(report(Provider.SERPAPI).notGrouped()).isZero();
    }

    @Test
    void theTokenIsStoredAndTheTravelerOnlySeesThatTheLinkCanBeAskedFor() {
        ignav.reply(success(rawOfferWithToken("ign-001", "1000.00", "marker-token")));

        Offer shown = onlyIgnav().getFirst();

        assertThat(ignav.results.lastStored.offers().getFirst().bookingToken().value())
                .isEqualTo("marker-token");
        assertThat(shown.bookingLinkOnRequest()).isTrue();
        assertThat(shown.toString()).doesNotContain("marker-token");

        ignav.results.stored = ignav.results.lastStored;
        assertThat(onlyIgnav().getFirst().bookingLinkOnRequest())
                .as("from the stored search")
                .isTrue();
    }

    @Test
    void anOfferWithALinkDoesNotOfferToAskForIt() {
        Offer shown = onlyIgnav().getFirst();

        assertThat(shown.bookingLink()).isNotNull();
        assertThat(shown.bookingLinkOnRequest()).isFalse();
    }

    @Test
    void aSearchThatIsNotStoredOffersNoLinkBecauseAPressWouldAnswerGone() {
        RawOffer withToken = rawOfferWithToken("ign-001", "1000.00", "marker-token");
        ignav.reply(success(withToken)).reply(success(withToken));
        air.reply(success(withToken));

        ignav.results.storeFails = true;
        assertThat(onlyIgnav()).extracting(Offer::bookingLinkOnRequest).containsExactly(false);

        ignav.results.storeFails = false;
        ignav.results.tooLarge = true;
        assertThat(onlyIgnav()).extracting(Offer::bookingLinkOnRequest).containsExactly(false);

        assertThat(flights(List.of(air)).search(VALID).offers())
                .extracting(Offer::bookingLinkOnRequest)
                .containsExactly(false);
    }

    @Test
    void theIdOfAnOfferNamesItsSearchOnlyWhenTheSiteIsStored() {
        SearchResult result = flights(List.of(air)).search(VALID);

        assertThat(result.offers().getFirst().offerId().searchFingerprint()).isNull();
        assertThat(onlyIgnav().getFirst().offerId().searchFingerprint()).isEqualTo(ignav.results.readFingerprint);
    }

    @Test
    void everySearchHasItsOwnIdAndEverySiteItsTime() {
        ignav.reply(Duration.ofMillis(250), FakeSite.SIMULATED);
        serpApi.reply(Duration.ofMillis(1_200), FakeSite.SIMULATED);
        SearchFlights flights = flights(all);

        SearchResult first = flights.search(VALID);

        assertThat(first.searchId()).isEqualTo("search-1");
        assertThat(flights.search(VALID).searchId()).isEqualTo("search-2");
        assertThat(first.providers()).extracting(ProviderOutcome::latencyMs).containsExactly(250L, 1_200L, 0L);
        assertThat(report(Provider.SERPAPI).outcome().latencyMs()).isEqualTo(1_200);
    }

    // ---- helpers

    private SearchResult search(Input input) {
        return flights(all).search(input);
    }

    private List<Offer> onlyIgnav() {
        return flights(List.of(ignav)).search(VALID).offers();
    }

    /** The outcomes are reported by the search, here to the metrics of the first site. */
    private SearchFlights flights(List<FakeSite> sites) {
        int[] ids = {0};
        return new SearchFlights(
                new SearchRequestValidator(Set.of("BOG", "MAD")::contains, Clock.fixed(NOW, ZoneOffset.UTC)),
                sites.stream().map(FakeSite::askSite).toList(),
                () -> RATES,
                new BestWeights(60, 30, 10),
                sites.getFirst().metrics,
                executor,
                () -> 0,
                () -> "search-" + ++ids[0]);
    }

    private OutcomeReport report(Provider provider) {
        return ignav.metrics.reports.stream()
                .filter(report -> report.outcome().provider() == provider)
                .findFirst()
                .orElseThrow();
    }

    private static List<ProviderStatus> statuses(SearchResult result) {
        return result.providers().stream().map(ProviderOutcome::status).toList();
    }

    private static List<String> ids(SearchResult result) {
        return result.offers().stream()
                .map(offer -> offer.offerId().providerOfferId())
                .toList();
    }

    private static ProviderAnswer success(RawOffer... offers) {
        return ProviderAnswer.success(CallResult.SIMULATED, List.of(offers));
    }

    private static RawOffer flight(String id, String amount, String flight) {
        return new RawOffer(
                id,
                amount,
                "USD",
                "REDIRECT",
                "https://www.example.com/" + id,
                null,
                List.of(ShownOffers.slice(645, flight)));
    }

    /** Each call ends only after the one before it in the list. */
    private static void endInOrder(List<FakeSite> sites) {
        CountDownLatch before = new CountDownLatch(0);
        for (FakeSite site : sites) {
            CountDownLatch waitFor = before;
            CountDownLatch ended = new CountDownLatch(1);
            site.duringTheCall = () -> {
                await(waitFor);
                ended.countDown();
            };
            before = ended;
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void await(CyclicBarrier barrier) {
        try {
            barrier.await(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("the sites were not asked at the same time", e);
        }
    }

    private static Input input(String currency) {
        return new Input(
                "BOG", "MAD", "2027-01-21", null, new PassengerCounts(1, null, null), "ECONOMY", currency, Set.of());
    }
}
