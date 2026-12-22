package com.skyroute.ignav.application;

import com.skyroute.ignav.application.IgnavCallsPort.Measured;
import com.skyroute.ignav.domain.ItineraryMapper;
import com.skyroute.ignav.domain.ItineraryMapper.Mapped;
import com.skyroute.ignav.domain.LeftOutReason;
import com.skyroute.ignav.domain.OfferSelection;
import com.skyroute.ignav.domain.ProviderOffer;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** One search with one call to Ignav (WF1). */
public class SearchFares {

    private final IgnavPort ignav;
    private final IgnavCallsPort calls;

    public SearchFares(IgnavPort ignav, IgnavCallsPort calls) {
        this.ignav = ignav;
        this.calls = calls;
    }

    public SearchOutcome search(ProviderSearchQuery query) {
        return calls.measure(Operation.SEARCH, () -> measured(query));
    }

    private Measured<SearchOutcome> measured(ProviderSearchQuery query) {
        boolean roundTrip = query.returnDate() != null;
        IgnavAnswer<List<Mapped>> answer = ignav.search(query, itinerary -> ItineraryMapper.map(itinerary, roundTrip));
        if (answer.end() != IgnavAnswer.End.CONTENT) {
            CallResult result = answer.failure(Operation.SEARCH);
            SearchOutcome outcome = result == CallResult.EMPTY
                    ? new ProviderSearchResult(answer.realCall(), List.of())
                    : failed(answer, result);
            return new Measured<>(outcome, IgnavCall.search(answer, result, 0, Map.of()));
        }
        return offers(answer);
    }

    private static Measured<SearchOutcome> offers(IgnavAnswer<List<Mapped>> answer) {
        List<Mapped> itineraries = answer.content();
        List<ProviderOffer> usable =
                itineraries.stream().map(Mapped::offer).filter(Objects::nonNull).toList();
        OfferSelection selection = OfferSelection.of(usable);
        Map<LeftOutReason, Integer> leftOut = leftOut(itineraries, selection);
        CallResult result;
        if (itineraries.isEmpty()) {
            result = CallResult.EMPTY;
        } else if (usable.isEmpty()) {
            // Itineraries came and none can be used: Ignav changed its format, which is not "no flights" (BR3.7).
            result = CallResult.UNREADABLE;
        } else {
            result = CallResult.SUCCESS;
        }
        SearchOutcome outcome = result == CallResult.UNREADABLE
                ? failed(answer, result)
                : new ProviderSearchResult(answer.realCall(), selection.offers());
        return new Measured<>(
                outcome, IgnavCall.search(answer, result, selection.offers().size(), leftOut));
    }

    private static Map<LeftOutReason, Integer> leftOut(List<Mapped> itineraries, OfferSelection selection) {
        Map<LeftOutReason, Integer> leftOut = new EnumMap<>(LeftOutReason.class);
        itineraries.stream()
                .map(Mapped::leftOut)
                .filter(Objects::nonNull)
                .forEach(reason -> leftOut.merge(reason, 1, Integer::sum));
        if (selection.repeated() > 0) {
            leftOut.put(LeftOutReason.REPEATED, selection.repeated());
        }
        if (selection.overLimit() > 0) {
            leftOut.put(LeftOutReason.OVER_LIMIT, selection.overLimit());
        }
        return leftOut;
    }

    static ProviderFailure failed(IgnavAnswer<?> answer, CallResult result) {
        return new ProviderFailure(answer.realCall() && result == CallResult.UNREADABLE);
    }
}
