package com.edgefromzero.forum.moderation.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.forum.moderation.application.ModerateThreads;
import com.edgefromzero.forum.moderation.application.ModerationActor;
import com.edgefromzero.forum.reply.application.ReplyView;
import com.edgefromzero.forum.thread.application.ThreadView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * FRM-08: Moderators pin, lock, move, hide and restore a Thread, and hide or restore a Reply, under
 * {@code /api/v1/admin/forum/threads/{number}}. {@code FORUM_MODERATE} is checked on the application methods.
 */
@RestController
class ModerationController {

    private static final String THREAD = "/api/v1/admin/forum/threads/{number}";
    private static final String REPLY = THREAD + "/replies/{replyNumber}";

    private final ModerateThreads moderate;
    private final ClientIpResolver clientIps;

    ModerationController(ModerateThreads moderate, ClientIpResolver clientIps) {
        this.moderate = moderate;
        this.clientIps = clientIps;
    }

    @PutMapping(THREAD + "/pin")
    ThreadView setThreadPin(
            Authentication authentication,
            @PathVariable long number,
            @Valid @RequestBody PinThreadRequest request,
            HttpServletRequest http) {
        return moderate.setThreadPin(actor(authentication, http), number, request.scope());
    }

    @PutMapping(THREAD + "/lock")
    ThreadView setThreadLock(
            Authentication authentication,
            @PathVariable long number,
            @Valid @RequestBody LockThreadRequest request,
            HttpServletRequest http) {
        return moderate.setThreadLock(actor(authentication, http), number, request.locked());
    }

    @PutMapping(THREAD + "/category")
    ThreadView moveThread(
            Authentication authentication,
            @PathVariable long number,
            @Valid @RequestBody MoveThreadRequest request,
            HttpServletRequest http) {
        return moderate.moveThread(actor(authentication, http), number, request.categoryId());
    }

    @PostMapping(THREAD + "/hide")
    ThreadView hideThread(
            Authentication authentication,
            @PathVariable long number,
            @Valid @RequestBody(required = false) @Nullable HideRequest request,
            HttpServletRequest http) {
        return moderate.hideThread(actor(authentication, http), number, reason(request));
    }

    @PostMapping(THREAD + "/restore")
    ThreadView restoreThread(Authentication authentication, @PathVariable long number, HttpServletRequest http) {
        return moderate.restoreThread(actor(authentication, http), number);
    }

    @PostMapping(REPLY + "/hide")
    ReplyView hideReply(
            Authentication authentication,
            @PathVariable long number,
            @PathVariable int replyNumber,
            @Valid @RequestBody(required = false) @Nullable HideRequest request,
            HttpServletRequest http) {
        return moderate.hideReply(actor(authentication, http), number, replyNumber, reason(request));
    }

    @PostMapping(REPLY + "/restore")
    ReplyView restoreReply(
            Authentication authentication,
            @PathVariable long number,
            @PathVariable int replyNumber,
            HttpServletRequest http) {
        return moderate.restoreReply(actor(authentication, http), number, replyNumber);
    }

    private static String reason(@Nullable HideRequest request) {
        return request == null ? null : request.reason();
    }

    private ModerationActor actor(Authentication authentication, HttpServletRequest http) {
        try {
            return new ModerationActor(UUID.fromString(authentication.getName()), clientIps.resolve(http));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
