package com.skyroute.search.application;

/**
 * What a provider call needs before it can be made: a {@link Reservation}, or proof that the provider has no limits.
 * No code path can skip the quota (NFR17.2).
 */
public sealed interface CallAuthorization permits Reservation, UnmeteredCall {}
