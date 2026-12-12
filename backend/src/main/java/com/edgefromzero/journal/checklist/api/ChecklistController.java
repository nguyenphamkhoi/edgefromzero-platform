package com.edgefromzero.journal.checklist.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.checklist.application.ChecklistView;
import com.edgefromzero.journal.checklist.application.MyChecklist;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * JRN-12: the signed-in Member's Pre-trade checklist. {@code JOURNAL_USE} and the owner check are on the application
 * method; the account is read from {@code Authentication}. The answer is {@code private, no-store} (journal content).
 */
@RestController
@RequestMapping("/api/v1/journal/checklist")
class ChecklistController {

    private final MyChecklist checklist;

    ChecklistController(MyChecklist checklist) {
        this.checklist = checklist;
    }

    /** The chosen Setup's Rules in order, then up to three "Avoid: <Mistake>" items; without a Setup only the latter. */
    @GetMapping
    ChecklistView getMyChecklist(
            Authentication authentication, @RequestParam(required = false) UUID setupId, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
        return checklist.getMyChecklist(member(authentication), setupId);
    }

    private static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
