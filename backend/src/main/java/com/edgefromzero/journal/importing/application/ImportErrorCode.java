package com.edgefromzero.journal.importing.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of the MT5 report import (JRN-03). */
public enum ImportErrorCode implements ErrorCode {
    /** The file is larger than 5 MB or has more than 5 000 data rows. */
    IMPORT_FILE_TOO_LARGE(HttpStatus.BAD_REQUEST),
    /** Neither an HTML document with a "Positions" table nor a delimited text with a header line. */
    IMPORT_FORMAT_UNKNOWN(HttpStatus.BAD_REQUEST),
    /** A required column is missing; the detail names it. */
    IMPORT_LAYOUT_UNKNOWN(HttpStatus.BAD_REQUEST),
    /** The report's login is not the one stored for the account; send {@code confirmAccount=true} to import anyway. */
    IMPORT_ACCOUNT_MISMATCH(HttpStatus.CONFLICT),
    /** No Import batch of the caller has this id; another member's batch answers the same, also to an Administrator. */
    IMPORT_NOT_FOUND(HttpStatus.NOT_FOUND),
    /** The batch is already undone (decision 15). */
    IMPORT_ALREADY_UNDONE(HttpStatus.CONFLICT);

    private final HttpStatus status;

    ImportErrorCode(HttpStatus status) {
        this.status = status;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public HttpStatus status() {
        return status;
    }
}
