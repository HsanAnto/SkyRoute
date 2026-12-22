package com.skyroute.search.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Collects the broken rules of one request; a field of the wrong type is reported once and then left alone. */
final class InputCheck {

    private final Set<String> wrongType;
    private final List<FieldError> errors = new ArrayList<>();

    /** @param wrongType names of the fields that were present with a value of another type */
    InputCheck(Set<String> wrongType) {
        this.wrongType = wrongType;
    }

    boolean wrongType(String field) {
        if (wrongType.contains(field)) {
            error(field, "has the wrong type");
            return true;
        }
        return false;
    }

    /** True when the field has a readable value; otherwise its error is noted. */
    boolean present(String field, Object value) {
        if (wrongType(field)) {
            return false;
        }
        if (value == null) {
            error(field, "is required");
            return false;
        }
        return true;
    }

    void error(String field, String message) {
        errors.add(new FieldError(field, message));
    }

    Optional<Currency> currency(String code) {
        Optional<Currency> currency = Currency.of(code);
        if (currency.isEmpty() && present("currency", code)) {
            error("currency", "must be USD, EUR or COP");
        }
        return currency;
    }

    /**
     * Checks the counts of BR2.5.
     *
     * @param names how this request names each count, and the total
     */
    void passengers(PassengerCounts counts, Map<Passengers.Count, String> names) {
        boolean adultsReadable = present(names.get(Passengers.Count.ADULTS), counts.adults());
        boolean childrenReadable = !wrongType(names.get(Passengers.Count.CHILDREN));
        boolean infantsReadable = !wrongType(names.get(Passengers.Count.INFANTS));
        if (adultsReadable && childrenReadable && infantsReadable) {
            Passengers.check(counts.adults(), counts.childrenOrZero(), counts.infantsOrZero())
                    .forEach((count, message) -> error(names.get(count), message));
            return;
        }
        // The rules that compare counts need all of them; the others are still checked one by one.
        Passengers.check(
                        adultsReadable ? counts.adults() : 1,
                        Math.min(counts.childrenOrZero(), 0),
                        Math.min(counts.infantsOrZero(), 0))
                .forEach((count, message) -> {
                    if (count != Passengers.Count.TOTAL) {
                        error(names.get(count), message);
                    }
                });
    }

    void throwIfInvalid() {
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
    }
}
