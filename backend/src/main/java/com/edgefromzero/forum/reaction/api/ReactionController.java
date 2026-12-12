package com.edgefromzero.forum.reaction.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.reaction.application.ManageReactions;
import com.edgefromzero.forum.reaction.application.ReactionsView;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * FRM-06: a Member toggles a Reaction on a Thread's first post or on a Reply. {@code FORUM_PARTICIPATE}, the Mute and the
 * own-post check are on the application methods.
 */
@RestController
class ReactionController {

    private static final String THREAD = "/api/v1/forum/threads/{number}/reactions";
    private static final String REPLY = "/api/v1/forum/threads/{number}/replies/{replyNumber}/reactions";

    private final ManageReactions manage;

    ReactionController(ManageReactions manage) {
        this.manage = manage;
    }

    @PostMapping(THREAD)
    ReactionsView toggleThreadReaction(
            Authentication authentication,
            @PathVariable long number,
            @Valid @RequestBody ToggleReactionRequest request) {
        return manage.toggleThreadReaction(member(authentication), number, request.kind());
    }

    @PostMapping(REPLY)
    ReactionsView toggleReplyReaction(
            Authentication authentication,
            @PathVariable long number,
            @PathVariable int replyNumber,
            @Valid @RequestBody ToggleReactionRequest request) {
        return manage.toggleReplyReaction(member(authentication), number, replyNumber, request.kind());
    }

    private static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
