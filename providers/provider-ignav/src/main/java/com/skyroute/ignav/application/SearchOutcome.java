package com.skyroute.ignav.application;

/** What a search answers. */
public sealed interface SearchOutcome permits ProviderSearchResult, ProviderFailure {}
