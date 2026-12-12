package com.edgefromzero.forum.report.api;

import com.edgefromzero.forum.report.application.DismissReports;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** ADM-04: the targets whose open Reports a bulk dismissal closes, 1 to 50. */
record DismissReportsRequest(
        @NotNull @Size(min = 1, max = DismissReports.MAX_TARGETS)
        List<@NotNull @Valid DismissTarget> targets) {

    /** One reported target. */
    record DismissTarget(
            @NotNull ReportTargetType targetType, @NotNull UUID targetId) {}
}
