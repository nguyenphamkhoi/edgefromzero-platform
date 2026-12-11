package com.edgefromzero.forum.thread.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.forum.thread.application.AcceptAnswers;
import com.edgefromzero.forum.thread.application.ForumActor;
import com.edgefromzero.forum.thread.application.ThreadView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * FRM-07: the Thread's author or a Moderator marks, changes and clears the Accepted answer under
 * {@code /api/v1/forum/threads/{number}/accepted-answer}. The rights, the Mute and the Q&amp;A mode are checked on the
 * application methods.
 */
@RestController
class AcceptedAnswerController {

    private static final String PATH = "/api/v1/forum/threads/{number}/accepted-answer";
    private static final String MODERATE = "FORUM_MODERATE";

    private final AcceptAnswers answers;
    private final ClientIpResolver clientIps;

    AcceptedAnswerController(AcceptAnswers answers, ClientIpResolver clientIps) {
        this.answers = answers;
        this.clientIps = clientIps;
    }

    @PutMapping(PATH)
    ThreadView acceptAnswer(
            Authentication authentication,
            @PathVariable long number,
            @Valid @RequestBody AcceptAnswerRequest request,
            HttpServletRequest http) {
        return answers.acceptAnswer(actor(authentication, http), number, request.replyNumber());
    }

    @DeleteMapping(PATH)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void clearAcceptedAnswer(Authentication authentication, @PathVariable long number, HttpServletRequest http) {
        answers.clearAcceptedAnswer(actor(authentication, http), number);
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
