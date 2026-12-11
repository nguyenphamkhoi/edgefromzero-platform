package com.edgefromzero.journal.mistake.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of the Mistake taxonomy (JRN-09); an unknown Trade is {@code TradeErrorCode.TRADE_NOT_FOUND}. */
public enum MistakeErrorCode implements ErrorCode {
    /** No Mistake of the caller has this id (another Member's Mistake included, also for an Administrator). */
    MISTAKE_NOT_FOUND(HttpStatus.NOT_FOUND),
    /** Another Mistake of the caller has the name, case ignored ({@code mistakes_user_name_uq}). */
    MISTAKE_NAME_TAKEN(HttpStatus.CONFLICT),
    /** A merged Mistake made active again (decision 21). */
    MISTAKE_MERGED(HttpStatus.CONFLICT),
    /** A merge into the same Mistake, or with a retired source or target (decision 21). */
    MISTAKE_MERGE_INVALID(HttpStatus.CONFLICT),
    /** A retired Mistake added to a Trade that does not have it yet (decision 21). */
    MISTAKE_RETIRED(HttpStatus.CONFLICT),
    /** The caller already keeps the most Mistakes allowed ({@link MyMistakes#MAX_MISTAKES}, retired ones included). */
    MISTAKE_LIMIT_REACHED(HttpStatus.CONFLICT);

    private final HttpStatus status;

    MistakeErrorCode(HttpStatus status) {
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
