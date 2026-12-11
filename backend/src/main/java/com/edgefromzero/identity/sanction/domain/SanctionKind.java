package com.edgefromzero.identity.sanction.domain;

/** What a sanction does: a ban stops the login, a mute stops new forum posts (Phase 2 enforces it). */
public enum SanctionKind {
    BAN,
    MUTE
}
