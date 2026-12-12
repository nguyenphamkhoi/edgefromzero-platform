package com.edgefromzero.notification.inapp.domain;

/**
 * What a Notification is about (Phase 2 plan decision 10). {@link #RULE_ALERT} and {@link #WEEKLY_REVIEW_DUE} are
 * reserved for Phase 3: nothing writes them yet. {@code NEW_POST} is a Preference only (digest or off) and never a row,
 * so it is not a value here.
 */
public enum NotificationType {
    REPLY_IN_WATCHED,
    MENTION,
    ANSWER_ACCEPTED,
    REPORT_OUTCOME,
    MODERATION_QUEUE,
    RULE_ALERT,
    WEEKLY_REVIEW_DUE
}
