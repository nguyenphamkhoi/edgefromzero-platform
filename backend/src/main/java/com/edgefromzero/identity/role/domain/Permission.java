package com.edgefromzero.identity.role.domain;

/** One named thing an account may do; code authorises by permission, never by role (ARCHITECTURE 3.2). */
public enum Permission {
    // Member permissions: need a verified email, no second factor.
    FORUM_PARTICIPATE(false),
    JOURNAL_USE(false),
    // Staff permissions: only in a token with {@code mfa: true}.
    USER_MUTE(true),
    SANCTION_VIEW(true),
    USER_MANAGE(true),
    USER_BAN(true),
    ROLE_ASSIGN(true),
    AUDIT_READ(true),
    POST_WRITE(true),
    POST_SUBMIT(true),
    POST_IMAGE_UPLOAD(true),
    MODERATION_QUEUE(true),
    FORUM_MODERATE(true),
    REPORT_READ(true),
    POST_PUBLISH(true),
    SITE_SETTINGS(true),
    NEWSLETTER_SEND(true),
    REDIRECT_MANAGE(true),
    TEMPLATE_EDIT(true),
    EMAIL_HEALTH(true),
    DASHBOARD_VIEW(true),
    CATEGORY_MANAGE(true);

    private final boolean staff;

    Permission(boolean staff) {
        this.staff = staff;
    }

    /** True for every permission except {@code FORUM_PARTICIPATE} and {@code JOURNAL_USE}. */
    public boolean isStaff() {
        return staff;
    }
}
