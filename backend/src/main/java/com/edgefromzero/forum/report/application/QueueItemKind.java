package com.edgefromzero.forum.report.application;

/** What a Moderation queue item is: a target with open Reports, or a Forum post that waits for approval (FRM-14). */
public enum QueueItemKind {
    REPORT,
    PENDING_APPROVAL
}
