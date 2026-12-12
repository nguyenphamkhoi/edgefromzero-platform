package com.edgefromzero.forum.report.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.moderation.application.ModerationActor;
import com.edgefromzero.forum.report.domain.ReportDecision;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

/**
 * ADM-04: a holder of {@code FORUM_MODERATE} dismisses the open Reports of up to {@value #MAX_TARGETS} targets. Each
 * target runs FRM-12's {@code DISMISS} decision through the {@link DecideReports} bean, so through its transactional proxy:
 * every target gets its own transaction, audit entry {@code report.decided} and {@code forum.report.decided} event, and
 * a refused target rolls back alone. This method has no transaction of its own on purpose. A refusal (a target already
 * decided, never reported, or a post that waits for approval and so has no Reports) puts the target in {@code skipped}
 * with its code; there is no summary audit entry.
 */
@Service
public class DismissReports {

    public static final int MAX_TARGETS = 50;

    private final DecideReports decisions;

    public DismissReports(DecideReports decisions) {
        this.decisions = decisions;
    }

    /** Dismisses each target in order; 1 to {@value #MAX_TARGETS} targets, else {@code 400 VALIDATION_FAILED}. */
    @PreAuthorize("hasAuthority('FORUM_MODERATE')")
    public BulkDismissal dismissReportsInBulk(ModerationActor actor, List<Target> targets) {
        if (targets.isEmpty() || targets.size() > MAX_TARGETS) {
            throw new BusinessException(
                    CommonErrorCode.VALIDATION_FAILED, "Give 1 to " + MAX_TARGETS + " targets to dismiss.");
        }
        var dismissed = 0;
        var skipped = new ArrayList<BulkDismissal.SkippedTarget>();
        for (var target : targets) {
            try {
                decisions.decideReports(actor, target.targetType(), target.targetId(), ReportDecision.DISMISS, false);
                dismissed++;
            } catch (BusinessException refused) {
                skipped.add(new BulkDismissal.SkippedTarget(
                        target.targetType(),
                        target.targetId(),
                        refused.errorCode().code()));
            }
        }
        return new BulkDismissal(dismissed, List.copyOf(skipped));
    }

    /** A reported target. */
    public record Target(ReportTargetType targetType, UUID targetId) {}
}
