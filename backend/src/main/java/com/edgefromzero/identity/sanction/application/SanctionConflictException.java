package com.edgefromzero.identity.sanction.application;

import com.edgefromzero.identity.sanction.domain.SanctionKind;

/** {@code sanctions_active_uq} refused an insert: the account already has an active sanction of this kind. */
public class SanctionConflictException extends RuntimeException {

    private final transient SanctionKind kind;

    public SanctionConflictException(SanctionKind kind, Throwable cause) {
        super("An active " + kind + " exists", cause);
        this.kind = kind;
    }

    public SanctionKind kind() {
        return kind;
    }
}
