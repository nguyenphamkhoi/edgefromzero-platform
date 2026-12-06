package com.edgefromzero.identity.account.domain;

import java.util.Objects;

/** A registration value broke a rule of the domain. Carries the problem; the message never holds the value. */
public class RegistrationRejectedException extends RuntimeException {

    private final transient RegistrationProblem problem;

    public RegistrationRejectedException(RegistrationProblem problem, String message) {
        super(message);
        this.problem = Objects.requireNonNull(problem, "problem");
    }

    public RegistrationProblem problem() {
        return problem;
    }
}
