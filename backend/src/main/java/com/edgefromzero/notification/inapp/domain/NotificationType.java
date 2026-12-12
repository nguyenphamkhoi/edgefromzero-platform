package com.edgefromzero.notification.inapp.domain;

/**
 * What a Notification is about (Phase 2 plan decision 10). {@link #RULE_ALERT} (written by JRN-13's
 * {@code notification.rule-alert}) and {@link #WEEKLY_REVIEW_DUE} (written by JRN-11's {@code notification.weekly-review-due})
 * are Phase 3's, in-app only.
 * {@code NEW_POST} is a Preference only (digest or off) and never a row, so it is not a value here.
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
