package com.skyroute.ignav.application;

import com.skyroute.ignav.application.IgnavCallsPort.Measured;
import com.skyroute.ignav.domain.BookingToken;
import com.skyroute.ignav.domain.LinkChoice;
import java.util.Map;

/** One link lookup with one call to Ignav (WF2). */
public class FindBookingLink {

    private final IgnavPort ignav;
    private final IgnavCallsPort calls;
    private final boolean includeAgencies;

    /** @param includeAgencies whether a link of a travel agency is also suitable */
    public FindBookingLink(IgnavPort ignav, IgnavCallsPort calls, boolean includeAgencies) {
        this.ignav = ignav;
        this.calls = calls;
        this.includeAgencies = includeAgencies;
    }

    /** @param slices directions of the trip, 1 or 2 */
    public BookingLinkOutcome find(BookingToken token, int slices) {
        return calls.measure(Operation.BOOKING_LINK, () -> measured(token, slices));
    }

    private Measured<BookingLinkOutcome> measured(BookingToken token, int slices) {
        TripType trip = TripType.ofSlices(slices);
        IgnavAnswer<LinkOptions> answer = ignav.bookingLinks(token);
        if (answer.end() != IgnavAnswer.End.CONTENT) {
            CallResult result = answer.failure(Operation.BOOKING_LINK);
            BookingLinkOutcome outcome = switch (result) {
                case EMPTY -> new BookingLinkResult(answer.realCall(), null);
                case GONE -> new OfferGone(answer.usesAllowance());
                default -> new ProviderFailure(answer.usesAllowance());
            };
            return new Measured<>(outcome, IgnavCall.bookingLink(answer, trip, result, Map.of()));
        }
        LinkOptions options = answer.content();
        LinkChoice choice = LinkChoice.of(options.links(), options.currency(), slices, includeAgencies);
        CallResult result = choice.link() == null ? CallResult.EMPTY : CallResult.SUCCESS;
        return new Measured<>(
                new BookingLinkResult(answer.realCall(), choice.link()),
                IgnavCall.bookingLink(answer, trip, result, choice.skipped()));
    }
}
