package com.edgefromzero.forum.history.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.history.application.ForumRevisionPage;
import com.edgefromzero.forum.history.application.ReadEditHistory;
import com.edgefromzero.forum.thread.application.ForumActor;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * FRM-09: the author of a post and a holder of {@code FORUM_MODERATE} read its edit history under
 * {@code /api/v1/forum/threads/{number}}; the data-level check is on the application methods. Never public.
 */
@RestController
class EditHistoryController {

    private static final String THREAD = "/api/v1/forum/threads/{number}";
    private static final String MODERATE = "FORUM_MODERATE";

    private final ReadEditHistory read;

    EditHistoryController(ReadEditHistory read) {
        this.read = read;
    }

    @GetMapping(THREAD + "/revisions")
    ForumRevisionPage listThreadRevisions(
            Authentication authentication,
            @PathVariable long number,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return read.listThreadRevisions(actor(authentication), number, page, size);
    }

    @GetMapping(THREAD + "/replies/{replyNumber}/revisions")
    ForumRevisionPage listReplyRevisions(
            Authentication authentication,
            @PathVariable long number,
            @PathVariable int replyNumber,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return read.listReplyRevisions(actor(authentication), number, replyNumber, page, size);
    }

    private static ForumActor actor(Authentication authentication) {
        try {
            var moderator = authentication.getAuthorities().stream()
                    .anyMatch(authority -> MODERATE.equals(authority.getAuthority()));
            return new ForumActor(UUID.fromString(authentication.getName()), moderator, null);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
