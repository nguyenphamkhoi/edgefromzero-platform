package com.edgefromzero.forum.readtracking.domain;

/** A "seen" ping's position is negative or above the Thread's highest shown Reply; answered as {@code 400}. */
public class ReadPositionRejectedException extends RuntimeException {

    public ReadPositionRejectedException(String message) {
        super(message);
    }
}
