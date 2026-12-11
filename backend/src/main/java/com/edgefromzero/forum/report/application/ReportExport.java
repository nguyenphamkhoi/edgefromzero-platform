package com.edgefromzero.forum.report.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Reports a member filed, for their data export (IDN-12, Phase 2 decision 33): target type, reason, text, status and
 * creation. Reports about the member's own content are not theirs and stay out.
 */
@Service
public class ReportExport {

    private final ReportStore store;

    public ReportExport(ReportStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public List<ReportStore.ExportedReport> reportsOf(UUID userId) {
        return store.filedBy(userId);
    }
}
