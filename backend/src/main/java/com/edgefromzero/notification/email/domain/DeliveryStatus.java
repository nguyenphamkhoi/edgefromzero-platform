package com.edgefromzero.notification.email.domain;

/**
 * Status of an email delivery: {@code PENDING} waits for the sender job, {@code SENT} went out, {@code FAILED} ran out of
 * attempts, {@code DISCARDED} was given up by an Administrator (ADM-06). Only a {@code FAILED} delivery is retried
 * ({@code PENDING} again) or discarded.
 */
public enum DeliveryStatus {
    PENDING,
    SENT,
    FAILED,
    DISCARDED
}
