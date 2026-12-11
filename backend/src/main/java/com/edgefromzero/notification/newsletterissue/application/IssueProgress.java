package com.edgefromzero.notification.newsletterissue.application;

/**
 * Where a send stands: sends written, sends whose delivery was sent, sends whose delivery failed or was discarded, and
 * sends still waiting.
 */
public record IssueProgress(int queued, int sent, int failed, int pending) {

    public static final IssueProgress NONE = new IssueProgress(0, 0, 0, 0);
}
