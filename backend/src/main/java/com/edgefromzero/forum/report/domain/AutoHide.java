package com.edgefromzero.forum.report.domain;

/**
 * The automatic hide (FRM-12): a Thread or a Reply is hidden pending review once {@link #THRESHOLD} open Reports come
 * from Members of Trust level {@link #MIN_TRUST_LEVEL} or more. A Member target is never hidden automatically.
 */
public final class AutoHide {

    public static final int THRESHOLD = 3;
    public static final int MIN_TRUST_LEVEL = 2;
    /** The reason written into the audit entry of the hide. */
    public static final String REASON = "reports";

    private AutoHide() {}

    /** Whether {@code trustedReporters} open Reports on a target of this type hide it. */
    public static boolean hides(ReportTargetType targetType, long trustedReporters) {
        return targetType != ReportTargetType.MEMBER && trustedReporters >= THRESHOLD;
    }

    /** Whether a reporter's Trust level counts towards the threshold. */
    public static boolean trusted(int trustLevel) {
        return trustLevel >= MIN_TRUST_LEVEL;
    }
}
