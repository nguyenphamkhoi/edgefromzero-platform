package com.edgefromzero.journal.plan.domain;

/** A Plan's fields break a rule; answered as {@code 400 VALIDATION_FAILED}. */
public class PlanRejectedException extends RuntimeException {

    public PlanRejectedException(String message) {
        super(message);
    }
}
