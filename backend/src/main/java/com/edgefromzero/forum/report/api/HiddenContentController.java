package com.edgefromzero.forum.report.api;

import com.edgefromzero.forum.report.application.HiddenContent;
import com.edgefromzero.forum.report.application.HiddenContentPage;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * ADM-04: the hidden Threads and Replies under {@code /api/v1/admin/moderation/hidden} ({@code MODERATION_QUEUE},
 * checked on the application method). Restoring goes through FRM-08's restore endpoints.
 */
@RestController
class HiddenContentController {

    private final HiddenContent hidden;

    HiddenContentController(HiddenContent hidden) {
        this.hidden = hidden;
    }

    /** {@code targetType} {@code THREAD} or {@code REPLY} (null for both); {@code q} at most 100 characters. */
    @GetMapping("/api/v1/admin/moderation/hidden")
    HiddenContentPage listHiddenContent(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + HiddenContent.DEFAULT_SIZE) int size,
            @RequestParam(required = false) @Nullable ReportTargetType targetType,
            @RequestParam(required = false) @Nullable String q) {
        return hidden.listHiddenContent(targetType, q, page, size);
    }
}
