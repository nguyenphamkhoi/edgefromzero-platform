package com.edgefromzero.notification.emailtemplate.application;

/** An unsaved template rendered with sample values: what a recipient would see, and nothing is sent. */
public record EmailTemplatePreview(String subject, String html, String text) {}
