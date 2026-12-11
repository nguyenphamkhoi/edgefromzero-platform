package com.edgefromzero.forum.report.application;

import com.edgefromzero.forum.report.domain.ReportDecision;

/** The answer to a Report decision: the decision taken and how many open Reports it closed. */
public record DecisionResult(ReportDecision decision, int closedReports) {}
