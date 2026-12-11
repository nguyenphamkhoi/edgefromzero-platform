package com.edgefromzero.forum.report.domain;

/** A Report is open until a Report decision closes it as upheld or dismissed. */
public enum ReportStatus {
    OPEN,
    UPHELD,
    DISMISSED
}
