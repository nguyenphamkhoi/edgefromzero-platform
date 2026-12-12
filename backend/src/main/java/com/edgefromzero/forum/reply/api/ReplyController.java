package com.edgefromzero.forum.reply.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.forum.antispam.application.PostSignals;
import com.edgefromzero.forum.reply.application.ManageReplies;
import com.edgefromzero.forum.reply.application.ReadReplies;
import com.edgefromzero.forum.reply.application.ReplyPage;
import com.edgefromzero.forum.reply.application.ReplyView;
import com.edgefromzero.forum.thread.application.ForumActor;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * FRM-04: Members reply, edit and delete their Replies under {@code /api/v1/forum/threads/{number}/replies}; every visitor
 * reads them under {@code /api/v1/public/forum/threads/{number}/replies}. {@code FORUM_PARTICIPATE}, the Mute and the
 * data-level checks are on the application methods.
 */
@RestController
class ReplyController {

    private static final String MEMBER = "/api/v1/forum/threads/{number}/replies";
    private static final String PUBLIC = "/api/v1/public/forum/threads/{number}/replies";
    private static final String MODERATE = "FORUM_MODERATE";

    private final ManageReplies manage;
    private final ReadReplies read;
    private final ClientIpResolver clientIps;

    ReplyController(ManageReplies manage, ReadReplies read, ClientIpResolver clientIps) {
        this.manage = manage;
        this.read = read;
        this.clientIps = clientIps;
    }

    @PostMapping(MEMBER)
    @ResponseStatus(HttpStatus.CREATED)
    ReplyView postReply(
            Authentication authentication,
            @PathVariable long number,
            @Valid @RequestBody PostReplyRequest request,
            HttpServletRequest http) {
        return manage.postReply(
                actor(authentication, http),
                number,
                request.bodyHtml(),
                request.replyToNumber(),
                new PostSignals(request.website(), request.captchaToken()));
    }

    /**
     * A caller with {@code FORUM_MODERATE} also reads hidden Replies and a hidden Thread's (FRM-08); a signed-in Member
     * also reads their own Replies that wait for approval, and the Replies of their own pending Thread (FRM-14).
     */
    @GetMapping(PUBLIC)
    ReplyPage listReplies(
            @Nullable Authentication authentication,
            @PathVariable long number,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return read.listReplies(number, page, size, viewerId(authentication), holdsModerate(authentication));
    }

    @PutMapping(MEMBER + "/{replyNumber}")
    ReplyView editReply(
            Authentication authentication,
            @PathVariable long number,
            @PathVariable int replyNumber,
            @Valid @RequestBody EditReplyRequest request,
            HttpServletRequest http) {
        return manage.editReply(
                actor(authentication, http), number, replyNumber, request.version(), request.bodyHtml());
    }

    @DeleteMapping(MEMBER + "/{replyNumber}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteOwnReply(
            Authentication authentication,
            @PathVariable long number,
            @PathVariable int replyNumber,
            HttpServletRequest http) {
        manage.deleteOwnReply(actor(authentication, http), number, replyNumber);
    }

    @Nullable
    private static UUID viewerId(@Nullable Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean holdsModerate(@Nullable Authentication authentication) {
        return authentication != null
                && authentication.getAuthorities().stream()
                        .anyMatch(authority -> MODERATE.equals(authority.getAuthority()));
    }

    private ForumActor actor(Authentication authentication, HttpServletRequest http) {
        try {
            var moderator = authentication.getAuthorities().stream()
                    .anyMatch(authority -> MODERATE.equals(authority.getAuthority()));
            return new ForumActor(UUID.fromString(authentication.getName()), moderator, clientIps.resolve(http));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
