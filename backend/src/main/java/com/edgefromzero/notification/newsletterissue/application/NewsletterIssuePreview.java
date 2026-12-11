package com.edgefromzero.notification.newsletterissue.application;

/** An issue rendered as a Subscriber gets it, with a sample unsubscribe address. */
public record NewsletterIssuePreview(String subject, String html, String text) {}
