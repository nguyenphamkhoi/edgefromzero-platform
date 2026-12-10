package com.edgefromzero.identity.sanction.domain;

import java.time.Instant;
import java.time.ZoneOffset;

/** The rules for the reason and the end date of a sanction (IDN-16). */
public final class SanctionTerms {

    public static final int REASON_MIN = 3;
    public static final int REASON_MAX = 500;

    private SanctionTerms() {}

    /** The trimmed reason, 3 to 500 characters of plain text (no control characters except line breaks). */
    public static String reason(String raw) {
        if (raw == null) {
            throw new SanctionRejectedException("A reason is required.");
        }
        var reason = raw.strip();
        if (reason.length() < REASON_MIN || reason.length() > REASON_MAX) {
            throw new SanctionRejectedException(
                    "The reason must be " + REASON_MIN + " to " + REASON_MAX + " characters.");
        }
        if (reason.chars().anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t')) {
            throw new SanctionRejectedException("The reason must be plain text.");
        }
        return reason;
    }

    /** A ban may be permanent ({@code null}); a mute needs an end at most one year away. The end is in the future. */
    public static Instant until(SanctionKind kind, Instant until, Instant now) {
        if (until == null) {
            if (kind == SanctionKind.MUTE) {
                throw new SanctionRejectedException("A mute needs an end date.");
            }
            return null;
        }
        if (!until.isAfter(now)) {
            throw new SanctionRejectedException("The end date must be in the future.");
        }
        if (kind == SanctionKind.MUTE
                && until.isAfter(now.atOffset(ZoneOffset.UTC).plusYears(1).toInstant())) {
            throw new SanctionRejectedException("A mute can last at most one year.");
        }
        return until;
    }

    /** Active = not lifted and (permanent or not yet over). */
    public static boolean isActive(Instant until, Instant liftedAt, Instant now) {
        return liftedAt == null && (until == null || until.isAfter(now));
    }
}
