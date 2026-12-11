package com.edgefromzero.forum.report.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.forum.moderation.application.ModerationActor;
import com.edgefromzero.forum.report.application.DecideReports;
import com.edgefromzero.forum.report.application.DecisionResult;
import com.edgefromzero.forum.report.application.ModerationQueue;
import com.edgefromzero.forum.report.application.ModerationQueueDetail;
import com.edgefromzero.forum.report.application.ModerationQueuePage;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * FRM-12: the Moderation queue under {@code /api/v1/admin/moderation/queue}: the list and one item
 * ({@code MODERATION_QUEUE}; reporters and texts with {@code REPORT_READ}), and the decision ({@code FORUM_MODERATE}).
 * Permissions are checked on the application methods.
 */
@RestController
class ModerationQueueController {

    private static final String QUEUE = "/api/v1/admin/moderation/queue";
    private static final String ITEM = QUEUE + "/{targetType}/{targetId}";
    private static final String REPORT_READ = "REPORT_READ";

    private final ModerationQueue queue;
    private final DecideReports decisions;
    private final ClientIpResolver clientIps;

    ModerationQueueController(ModerationQueue queue, DecideReports decisions, ClientIpResolver clientIps) {
        this.queue = queue;
        this.decisions = decisions;
        this.clientIps = clientIps;
    }

    @GetMapping(QUEUE)
    ModerationQueuePage listModerationQueue(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + ModerationQueue.DEFAULT_SIZE) int size,
            @RequestParam(required = false) @Nullable ReportTargetType targetType) {
        return queue.listModerationQueue(targetType, page, size);
    }

    @GetMapping(ITEM)
    ModerationQueueDetail getModerationQueueItem(
            Authentication authentication, @PathVariable ReportTargetType targetType, @PathVariable UUID targetId) {
        var canReadReports = authentication.getAuthorities().stream()
                .anyMatch(authority -> REPORT_READ.equals(authority.getAuthority()));
        return queue.getModerationQueueItem(targetType, targetId, canReadReports);
    }

    @PostMapping(ITEM + "/decision")
    DecisionResult decideReports(
            Authentication authentication,
            @PathVariable ReportTargetType targetType,
            @PathVariable UUID targetId,
            @Valid @RequestBody DecideReportsRequest request,
            HttpServletRequest http) {
        return decisions.decideReports(
                actor(authentication, http),
                targetType,
                targetId,
                request.decision(),
                Boolean.TRUE.equals(request.banRequest()));
    }

    private ModerationActor actor(Authentication authentication, HttpServletRequest http) {
        try {
            return new ModerationActor(UUID.fromString(authentication.getName()), clientIps.resolve(http));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
