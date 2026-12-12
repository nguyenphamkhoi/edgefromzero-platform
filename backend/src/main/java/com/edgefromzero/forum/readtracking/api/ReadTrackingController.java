package com.edgefromzero.forum.readtracking.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.readtracking.application.ReadTracking;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * FRM-15: the "seen" ping of a Thread page. Any signed-in Member (the path is authenticated); the position and the Visit
 * data are always the caller's own ({@code user_id} is the token's subject, no id in the path).
 */
@RestController
class ReadTrackingController {

    private final ReadTracking tracking;

    ReadTrackingController(ReadTracking tracking) {
        this.tracking = tracking;
    }

    @PostMapping("/api/v1/forum/threads/{number}/seen")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void markThreadSeen(
            Authentication authentication,
            @PathVariable long number,
            @Valid @RequestBody MarkThreadSeenRequest request) {
        tracking.markThreadSeen(member(authentication), number, request.lastReadNumber());
    }

    private static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
