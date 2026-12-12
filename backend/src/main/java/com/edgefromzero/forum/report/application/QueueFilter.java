package com.edgefromzero.forum.report.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.report.domain.ReportReason;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import java.time.Instant;
import org.springframework.lang.Nullable;

/**
 * ADM-04: the filters and the sort of the Moderation queue, AND-combined; a null filter matches every item. {@code reason}
 * matches a target with at least one open Report of that reason; {@code minReports} the targets with at least that many
 * open Reports; {@code from} (inclusive) and {@code to} (exclusive) bound the first Report's time (a pending post's
 * creation). A pending post (FRM-14) has no Reports, so {@code reason} or {@code minReports} leave it out.
 */
public record QueueFilter(
        @Nullable ReportTargetType targetType,
        @Nullable QueueItemKind kind,
        @Nullable ReportReason reason,
        @Nullable Integer minReports,
        @Nullable Instant from,
        @Nullable Instant to,
        QueueSort sort) {

    /** No filter, oldest first (FRM-12's queue). */
    public static QueueFilter none() {
        return new QueueFilter(null, null, null, null, null, null, QueueSort.OLDEST);
    }

    /** {@code 400 VALIDATION_FAILED} for {@code minReports} below 1 or {@code from} after {@code to}. */
    void check() {
        if (minReports != null && minReports < 1) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "minReports must be 1 or more.");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "from must not be after to.");
        }
    }

    /** The order of the queue: oldest first Report first (the default), or most open Reports first. */
    public enum QueueSort {
        OLDEST("oldest"),
        MOST_REPORTED("mostReported");

        private final String value;

        QueueSort(String value) {
            this.value = value;
        }

        /** The sort named by the query value {@code oldest} or {@code mostReported}; blank or null is {@code oldest}. */
        public static QueueSort parse(@Nullable String value) {
            if (value == null || value.isBlank()) {
                return OLDEST;
            }
            for (var sort : values()) {
                if (sort.value.equals(value.trim())) {
                    return sort;
                }
            }
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "sort must be oldest or mostReported.");
        }
    }
}
