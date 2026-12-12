package com.edgefromzero.notification.newsletterissue.domain;

/** The life of a newsletter issue: edited while {@code DRAFT}, queued while {@code SENDING}, then {@code SENT}. */
public enum IssueStatus {
    DRAFT,
    SENDING,
    SENT
}
