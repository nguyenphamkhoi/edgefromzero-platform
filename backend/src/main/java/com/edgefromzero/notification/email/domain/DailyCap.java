package com.edgefromzero.notification.email.domain;

/** The daily cap rule (plan decision 10): account emails always go, the other priorities stop at the limit. */
public final class DailyCap {

    private DailyCap() {}

    public static boolean allows(EmailPriority priority, int sentToday, int limit) {
        return priority == EmailPriority.ACCOUNT || sentToday < limit;
    }

    /** How many emails of a priority other than account may still go today; never negative. */
    public static int remaining(int sentToday, int limit) {
        return Math.max(0, limit - sentToday);
    }
}
