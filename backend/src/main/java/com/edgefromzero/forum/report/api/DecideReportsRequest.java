package com.edgefromzero.forum.report.api;

import com.edgefromzero.forum.report.domain.ReportDecision;
import jakarta.validation.constraints.NotNull;
import org.springframework.lang.Nullable;

/** A Report decision; {@code banRequest} (default false) asks the Administrators to Ban the author. */
record DecideReportsRequest(
        @NotNull ReportDecision decision, @Nullable Boolean banRequest) {}
