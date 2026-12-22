package com.skyroute.ignav.application;

import com.skyroute.ignav.domain.BookingToken;
import com.skyroute.ignav.domain.Itinerary;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

/** Ignav and the measurements, both under the control of a test. */
final class FakeIgnav implements IgnavPort, IgnavCallsPort {

    final List<String> asked = new ArrayList<>();
    final List<IgnavCall> measured = new ArrayList<>();

    List<Itinerary> itineraries = List.of();
    LinkOptions options;
    boolean realCall;
    /** When set, answered instead of the itineraries or the links. */
    IgnavAnswer<?> failure;

    @Override
    public <T> IgnavAnswer<List<T>> search(ProviderSearchQuery query, Function<Itinerary, T> map) {
        asked.add("search " + query.origin());
        if (failure != null) {
            return failed();
        }
        return IgnavAnswer.content(
                realCall, new ArrayList<>(itineraries.stream().map(map).toList()));
    }

    @Override
    public IgnavAnswer<LinkOptions> bookingLinks(BookingToken token) {
        asked.add("links " + token.value());
        return failure != null ? failed() : IgnavAnswer.content(realCall, options);
    }

    @Override
    public <T> T measure(Operation operation, Supplier<Measured<T>> call) {
        Measured<T> result = call.get();
        measured.add(result.call());
        return result.answer();
    }

    /** The only call that was measured. */
    IgnavCall call() {
        if (measured.size() != 1 || asked.size() != 1) {
            throw new AssertionError("asked " + asked + ", measured " + measured);
        }
        return measured.getFirst();
    }

    void answersError(int status, IgnavCode code) {
        failure = IgnavAnswer.error(realCall, status, code);
    }

    @SuppressWarnings("unchecked")
    private <T> IgnavAnswer<T> failed() {
        return (IgnavAnswer<T>) failure;
    }

    static List<Itinerary> none() {
        return Collections.singletonList(null);
    }
}
