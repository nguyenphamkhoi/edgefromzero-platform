package com.edgefromzero.journal.mistake.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.mistake.api.MistakeRequests.CreateMistakeRequest;
import com.edgefromzero.journal.mistake.api.MistakeRequests.MergeMistakeRequest;
import com.edgefromzero.journal.mistake.api.MistakeRequests.UpdateMistakeRequest;
import com.edgefromzero.journal.mistake.application.MergeResult;
import com.edgefromzero.journal.mistake.application.MistakeView;
import com.edgefromzero.journal.mistake.application.MyMistakes;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * JRN-09: the signed-in Member's Mistakes. {@code JOURNAL_USE} and the owner check are on the application methods; the
 * account is read from {@code Authentication}. Every answer is {@code private, no-store} (journal content).
 */
@RestController
@RequestMapping("/api/v1/journal/mistakes")
class MistakeController {

    static final String PRIVATE_NO_STORE = "private, no-store";

    private final MyMistakes mistakes;

    MistakeController(MyMistakes mistakes) {
        this.mistakes = mistakes;
    }

    /** By group, then name; the first read copies the default list (at most 200 rows, so one answer). */
    @GetMapping
    List<MistakeView> listMyMistakes(
            Authentication authentication,
            @RequestParam(defaultValue = "false") boolean includeRetired,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return mistakes.listMyMistakes(member(authentication), includeRetired);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    MistakeView createMistake(
            Authentication authentication,
            @Valid @RequestBody CreateMistakeRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return mistakes.createMistake(member(authentication), request.group(), request.name());
    }

    @PutMapping("/{id}")
    MistakeView updateMistake(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateMistakeRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return mistakes.updateMistake(member(authentication), id, request.group(), request.name(), request.retired());
    }

    @PostMapping("/{id}/merge")
    MergeResult mergeMistake(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody MergeMistakeRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return mistakes.mergeMistake(member(authentication), id, request.targetId());
    }

    static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
