package com.skyroute.search.domain;

/** Passenger counts as sent, before any rule was checked; missing children and infants count as 0 (BR2.5). */
public record PassengerCounts(Integer adults, Integer children, Integer infants) {

    int childrenOrZero() {
        return children == null ? 0 : children;
    }

    int infantsOrZero() {
        return infants == null ? 0 : infants;
    }

    /** The counts as a valid value; they must have been checked before. */
    Passengers toPassengers() {
        return new Passengers(adults, childrenOrZero(), infantsOrZero());
    }
}
