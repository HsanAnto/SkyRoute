package com.skyroute.ignav.domain;

/** A setting that stops the start. It names the variable and what to do, never the value (BR1.3). */
public class InvalidSettingException extends RuntimeException {

    private final String variable;
    private final String problem;
    private final String action;

    public InvalidSettingException(String variable, String problem, String action) {
        super(variable + " " + problem + ". " + action);
        this.variable = variable;
        this.problem = problem;
        this.action = action;
    }

    public String variable() {
        return variable;
    }

    public String problem() {
        return problem;
    }

    public String action() {
        return action;
    }
}
