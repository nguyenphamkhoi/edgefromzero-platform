package com.edgefromzero.identity.attempt.application;

/** Gives attempts back after a success (IDN-03): the login keeps only failures in its counters. */
public interface AttemptCounterReset {

    /** Deletes the counter of {@code key}. */
    void clear(String key);

    /** Takes one attempt off the counter of {@code key} (never below zero). */
    void release(String key);
}
