package com.skyroute.search.application;

import com.skyroute.search.domain.BookingLink;
import java.util.Objects;

/**
 * The result of one link lookup, so that a repeated press makes no call (BR5.2).
 *
 * @param storingId the storing of the search it belongs to; it does not apply to another one
 * @param link the link, or {@code null} when the provider had no suitable one
 */
public record StoredLink(String storingId, BookingLink link) {

    public StoredLink {
        Objects.requireNonNull(storingId, "storingId");
    }
}
