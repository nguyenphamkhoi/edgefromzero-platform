package com.edgefromzero.forum.report.api;

import com.edgefromzero.forum.report.domain.ReportReason;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** A Report: the target, a reason and a plain text of at most 500 characters (required for {@code OTHER}). */
record ReportContentRequest(
        @NotNull ReportTargetType targetType,
        @NotNull UUID targetId,
        @NotNull ReportReason reason,
        @Nullable @Size(max = 500) String text) {}
