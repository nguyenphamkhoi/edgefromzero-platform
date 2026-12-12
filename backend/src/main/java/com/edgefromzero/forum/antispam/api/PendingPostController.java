package com.edgefromzero.forum.antispam.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.forum.antispam.application.PendingPosts;
import com.edgefromzero.forum.antispam.application.PostKind;
import com.edgefromzero.forum.moderation.application.ModerationActor;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * FRM-14: a Moderator approves or rejects a Forum post that waits for approval, under
 * {@code /api/v1/admin/moderation/pending/{targetType}/{targetId}} ({@code FORUM_MODERATE}, checked on the application
 * methods). The posts themselves are listed in FRM-12's Moderation queue ({@code kind: PENDING_APPROVAL}).
 */
@RestController
class PendingPostController {

    private static final String ITEM = "/api/v1/admin/moderation/pending/{targetType}/{targetId}";

    private final PendingPosts pending;
    private final ClientIpResolver clientIps;

    PendingPostController(PendingPosts pending, ClientIpResolver clientIps) {
        this.pending = pending;
        this.clientIps = clientIps;
    }

    @PostMapping(ITEM + "/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void approvePendingPost(
            Authentication authentication,
            @PathVariable PostKind targetType,
            @PathVariable UUID targetId,
            HttpServletRequest http) {
        pending.approvePendingPost(actor(authentication, http), targetType, targetId);
    }

    @PostMapping(ITEM + "/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void rejectPendingPost(
            Authentication authentication,
            @PathVariable PostKind targetType,
            @PathVariable UUID targetId,
            HttpServletRequest http) {
        pending.rejectPendingPost(actor(authentication, http), targetType, targetId);
    }

    private ModerationActor actor(Authentication authentication, HttpServletRequest http) {
        try {
            return new ModerationActor(UUID.fromString(authentication.getName()), clientIps.resolve(http));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
