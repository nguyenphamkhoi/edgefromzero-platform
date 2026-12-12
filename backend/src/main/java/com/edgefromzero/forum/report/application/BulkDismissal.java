package com.edgefromzero.forum.report.application;

import com.edgefromzero.forum.report.domain.ReportTargetType;
import java.util.List;
import java.util.UUID;

/**
 * ADM-04: the answer to a bulk dismissal: how many targets were dismissed, and the targets that were not, each with the
 * error code FRM-12's decision answered ({@code REPORTS_ALREADY_DECIDED}, {@code NOT_FOUND}, ...).
 */
public record BulkDismissal(int dismissed, List<SkippedTarget> skipped) {

    /** A target the dismissal left alone, with the code of the refusal. */
    public record SkippedTarget(ReportTargetType targetType, UUID targetId, String code) {}
}
