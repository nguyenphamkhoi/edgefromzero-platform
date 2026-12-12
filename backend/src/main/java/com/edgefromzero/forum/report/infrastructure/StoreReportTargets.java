package com.edgefromzero.forum.report.infrastructure;

import com.edgefromzero.forum.facade.ReportTargets;
import com.edgefromzero.forum.report.application.ReportStore;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link ReportTargets} from {@link ReportStore#content}: one statement per call. */
@Component
class StoreReportTargets implements ReportTargets {

    private final ReportStore reports;

    StoreReportTargets(ReportStore reports) {
        this.reports = reports;
    }

    @Override
    public Optional<ReportedThread> threadOf(String targetType, UUID targetId) {
        ReportTargetType type;
        try {
            type = ReportTargetType.valueOf(targetType);
        } catch (IllegalArgumentException | NullPointerException unknown) {
            return Optional.empty();
        }
        return reports.content(type, targetId)
                .map(content -> new ReportedThread(
                        content.title(),
                        content.threadNumber(),
                        content.threadSlug(),
                        content.replyNumber(),
                        content.threadVisible(),
                        content.authorId()));
    }
}
