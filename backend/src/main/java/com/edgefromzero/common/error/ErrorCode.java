package com.edgefromzero.common.error;

import org.springframework.http.HttpStatus;

/** A stable, machine-readable error code with the HTTP status it is answered with. Modules implement it with enums. */
public interface ErrorCode {

    /** The value of the {@code code} property of the problem document, for example {@code NOT_FOUND}. */
    String code();

    HttpStatus status();
}
