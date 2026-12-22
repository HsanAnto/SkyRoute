package com.skyroute.ignav.config;

import com.skyroute.ignav.domain.InvalidSettingException;
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

/** Turns a refused setting at start into the variable and what to do, instead of a stack trace (NFR13.2). */
class InvalidSettingFailureAnalyzer extends AbstractFailureAnalyzer<InvalidSettingException> {

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, InvalidSettingException cause) {
        return new FailureAnalysis(cause.variable() + " " + cause.problem() + ".", cause.action(), cause);
    }
}
