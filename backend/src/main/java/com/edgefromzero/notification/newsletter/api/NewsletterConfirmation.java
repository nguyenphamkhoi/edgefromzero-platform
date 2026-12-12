package com.edgefromzero.notification.newsletter.api;

/** The answer of a successful Double opt-in: {@code {status: "CONFIRMED"}}. */
public record NewsletterConfirmation(String status) {}
