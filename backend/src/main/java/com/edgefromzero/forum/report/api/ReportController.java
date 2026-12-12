package com.edgefromzero.forum.report.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.report.application.FileReports;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** FRM-12: a Member reports a Thread, a Reply or a Member; {@code FORUM_PARTICIPATE} is checked on the application. */
@RestController
class ReportController {

    private final FileReports reports;

    ReportController(FileReports reports) {
        this.reports = reports;
    }

    @PostMapping("/api/v1/forum/reports")
    @ResponseStatus(HttpStatus.CREATED)
    FiledReport reportContent(Authentication authentication, @Valid @RequestBody ReportContentRequest request) {
        var id = reports.reportContent(
                member(authentication), request.targetType(), request.targetId(), request.reason(), request.text());
        return new FiledReport(id);
    }

    private static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
