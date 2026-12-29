package com.skyroute.search.application;

import com.skyroute.search.application.SearchMetricsPort.OutcomeReport;
import com.skyroute.search.domain.BestScore;
import com.skyroute.search.domain.BestWeights;
import com.skyroute.search.domain.LeftOutReason;
import com.skyroute.search.domain.Offer;
import com.skyroute.search.domain.OfferGrouping;
import com.skyroute.search.domain.PriceConverter;
import com.skyroute.search.domain.ProviderOutcome;
import com.skyroute.search.domain.SearchRequest;
import com.skyroute.search.domain.SearchRequestValidator;
import com.skyroute.search.domain.SearchResult;
import com.skyroute.search.domain.SearchStatus;
import com.skyroute.search.domain.SearchSummary;
import com.skyroute.search.domain.SearchTags;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Runs a search against every active provider at the same time and gives one answer (WF1). Each part ends within its own
 * limits, so the wait needs none. The answers are combined in the fixed order of the providers, never in the order in
 * which they came.
 */
public class SearchFlights {

    private final SearchRequestValidator validator;
    private final List<AskSite> sites;
    private final RatesPort rates;
    private final BestWeights weights;
    private final SearchMetricsPort metrics;
    private final Executor executor;
    private final LongSupplier nanoTime;
    private final Supplier<String> searchIds;

    /**
     * @param sites one for each active provider
     * @param executor runs each part on a thread of its own, with the context of the calling thread
     * @param searchIds gives every search its own ID
     */
    @SuppressWarnings("java:S107") // one parameter per port; a holder object would only hide them
    public SearchFlights(
            SearchRequestValidator validator,
            List<AskSite> sites,
            RatesPort rates,
            BestWeights weights,
            SearchMetricsPort metrics,
            Executor executor,
            LongSupplier nanoTime,
            Supplier<String> searchIds) {
        this.validator = validator;
        this.sites = sites.stream()
                .sorted(Comparator.comparing(site -> site.profile().provider()))
                .toList();
        this.rates = rates;
        this.weights = weights;
        this.metrics = metrics;
        this.executor = executor;
        this.nanoTime = nanoTime;
        this.searchIds = searchIds;
    }

    /**
     * @throws com.skyroute.search.domain.InvalidRequestException if the request breaks a rule; nothing is called
     * @throws NoProviderAvailableException if no provider answered and not all were skipped for their quota
     */
    public SearchResult search(SearchRequestValidator.Input input) {
        SearchRequest request = validator.validate(input);
        List<SiteAnswer> answers = askAll(request);
        OfferGrouping flights = OfferGrouping.of(show(answers, request));
        List<ProviderOutcome> outcomes =
                answers.stream().map(answer -> report(answer, flights)).toList();
        SearchSummary summary =
                SearchSummary.of(request, sites.stream().map(AskSite::profile).toList(), outcomes);
        SearchStatus status = SearchStatus.of(
                        outcomes.stream().map(ProviderOutcome::status).toList())
                .orElseThrow(() -> new NoProviderAvailableException(summary));
        List<Offer> bestFirst = BestScore.order(flights.cards(), weights);
        return new SearchResult(
                searchIds.get(),
                status,
                outcomes,
                bestFirst,
                SearchTags.of(bestFirst).orElse(null),
                summary);
    }

    private List<SiteAnswer> askAll(SearchRequest request) {
        long started = nanoTime.getAsLong();
        List<CompletableFuture<SiteAnswer>> parts = sites.stream()
                .map(site -> site.start(request, started, executor))
                .toList(); // all are started before the first one is waited for
        return parts.stream().map(CompletableFuture::join).toList();
    }

    private List<Offer> show(List<SiteAnswer> answers, SearchRequest request) {
        PriceConverter converter = new PriceConverter(rates.rates());
        return answers.stream()
                .flatMap(answer -> answer.run().offers().stream()
                        .map(offer -> Offer.show(
                                offer,
                                answer.provider(),
                                answer.searchFingerprint(),
                                request.currency(),
                                converter,
                                answer.stored())))
                .toList();
    }

    private ProviderOutcome report(SiteAnswer answer, OfferGrouping flights) {
        ProviderRun run = answer.run();
        ProviderOutcome outcome = new ProviderOutcome(
                answer.provider(),
                run.status(),
                flights.shownOffers(answer.provider()),
                run.fromCache(),
                answer.latencyMs());
        Map<LeftOutReason, Integer> leftOut = new EnumMap<>(LeftOutReason.class);
        leftOut.putAll(run.leftOut());
        Integer repeated = flights.repeated().get(answer.provider());
        if (repeated != null) {
            leftOut.put(LeftOutReason.SAME_FLIGHT, repeated);
        }
        int notGrouped = (int) flights.notGrouped().stream()
                .filter(offer -> offer.provider() == answer.provider())
                .count();
        metrics.outcome(
                new OutcomeReport(outcome, run.reason(), answer.attempts(), run.received(), leftOut, notGrouped));
        return outcome;
    }
}
