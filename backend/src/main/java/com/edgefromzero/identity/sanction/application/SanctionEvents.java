package com.edgefromzero.identity.sanction.application;

import java.time.Instant;
import java.util.UUID;

/** Event types and payloads of IDN-16 (ARCHITECTURE 6.4). */
public final class SanctionEvents {

    public static final String USER_BANNED = "identity.user.banned";
    public static final String USER_CHANGED = "identity.user.changed";
    public static final String AUDIT_BANNED = "user.banned";
    public static final String AUDIT_UNBANNED = "user.unbanned";
    public static final String AUDIT_MUTED = "user.muted";
    public static final String AUDIT_UNMUTED = "user.unmuted";

    private SanctionEvents() {}

    /** A ban started: {@code until} is null for a permanent ban. */
    public record UserBanned(UUID userId, Instant until) {}

    /** Which parts of the account changed ({@code ban} or {@code mute} here). */
    public record UserChanged(UUID userId, java.util.List<String> changed) {}
}
