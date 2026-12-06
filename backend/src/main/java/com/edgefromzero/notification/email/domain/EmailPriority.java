package com.edgefromzero.notification.email.domain;

/** Priority of an email, highest first; only {@link #ACCOUNT} ignores the daily cap. */
public enum EmailPriority {
    ACCOUNT,
    NOTIFICATION,
    DIGEST,
    NEWSLETTER
}
