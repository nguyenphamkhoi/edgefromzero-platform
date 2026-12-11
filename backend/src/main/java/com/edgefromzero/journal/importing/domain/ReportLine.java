package com.edgefromzero.journal.importing.domain;

/**
 * One row of a batch's stored report ({@code import_batches.report}): its line in the file, its position id (null when
 * the row had none), the outcome and the reason of a refused row (null otherwise).
 */
public record ReportLine(int line, String positionId, RowOutcome outcome, String reason) {}
