package com.edgefromzero.notification.digest.domain;

/** How often a Member gets the digest (NTF-05); a Member without a setting gets it weekly. */
public enum DigestFrequency {
    DAILY,
    WEEKLY;

    /** The frequency of a Member who never chose one. */
    public static final DigestFrequency DEFAULT = WEEKLY;
}
