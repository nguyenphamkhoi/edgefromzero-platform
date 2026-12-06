package com.edgefromzero.common.error;

import org.springframework.http.ProblemDetail;

/** Builds the RFC 7807 documents every error answer uses: the standard fields plus a {@code code} property. */
public final class Problems {

    public static final String CODE = "code";

    private Problems() {}

    public static ProblemDetail of(ErrorCode errorCode, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(errorCode.status(), detail);
        problem.setTitle(errorCode.status().getReasonPhrase());
        problem.setProperty(CODE, errorCode.code());
        return problem;
    }
}
