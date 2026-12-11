package com.edgefromzero.content.view.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.content.facade.PostStats;
import java.time.LocalDate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PostStats} for the dashboard (CMS-13 hand-over to ADM-03); one query per figure. */
@Service
public class ReadPostStats implements PostStats {

    private final ViewStore views;

    public ReadPostStats(ViewStore views) {
        this.views = views;
    }

    @Override
    @PreAuthorize("hasAuthority('DASHBOARD_VIEW')")
    @Transactional(readOnly = true)
    public PostCounts counts() {
        var byStatus = views.countPostsByStatus();
        return new PostCounts(
                byStatus.getOrDefault("DRAFT", 0L),
                byStatus.getOrDefault("IN_REVIEW", 0L),
                byStatus.getOrDefault("SCHEDULED", 0L),
                byStatus.getOrDefault("PUBLISHED", 0L),
                byStatus.getOrDefault("UNPUBLISHED", 0L));
    }

    @Override
    @PreAuthorize("hasAuthority('DASHBOARD_VIEW')")
    @Transactional(readOnly = true)
    public long views(LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "from must be on or before to.");
        }
        return views.viewsBetween(from, to);
    }
}
