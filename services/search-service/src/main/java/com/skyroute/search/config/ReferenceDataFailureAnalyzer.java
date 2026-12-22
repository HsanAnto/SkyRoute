package com.skyroute.search.config;

import com.skyroute.search.adapters.out.reference.ReferenceDataException;
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

/** Turns a wrong file at start into one clear line instead of a stack trace (NFR13.2). */
class ReferenceDataFailureAnalyzer extends AbstractFailureAnalyzer<ReferenceDataException> {

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, ReferenceDataException cause) {
        return new FailureAnalysis(cause.getMessage(), "Correct the file and start the service again.", cause);
    }
}
