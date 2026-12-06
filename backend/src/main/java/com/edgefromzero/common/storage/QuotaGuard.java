package com.edgefromzero.common.storage;

import com.edgefromzero.common.error.BusinessException;

/** Checks a per-user quota before a write (ADR 0010 point 4). */
public final class QuotaGuard {

    private QuotaGuard() {}

    /** Refuses with {@code QUOTA_EXCEEDED} when {@code used + adding} is more than {@code limit} bytes. */
    public static void check(long used, long adding, long limit) {
        if (used < 0 || adding < 0 || limit < 0) {
            throw new IllegalArgumentException("Byte counts cannot be negative");
        }
        if (used > limit || adding > limit - used) {
            throw new BusinessException(StorageErrorCode.QUOTA_EXCEEDED, "The storage quota is used up.");
        }
    }
}
