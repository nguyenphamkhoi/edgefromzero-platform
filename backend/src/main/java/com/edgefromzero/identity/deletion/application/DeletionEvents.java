package com.edgefromzero.identity.deletion.application;

import java.time.Instant;
import java.util.UUID;

/** Event types, payloads and audit actions of IDN-13 (ARCHITECTURE 6.4, ADR 0025). */
public final class DeletionEvents {

    public static final String DELETION_SCHEDULED = "identity.user.deletion-scheduled";
    public static final String DELETED = "identity.user.deleted";
    public static final String REQUESTED_AUDIT_ACTION = "user.deletion-requested";
    public static final String CANCELLED_AUDIT_ACTION = "user.deletion-cancelled";
    public static final String DELETED_AUDIT_ACTION = "user.deleted";
    public static final String KEY_PREFIX = "identity";

    private DeletionEvents() {}

    /** The page of the login link in the email. */
    public static String loginUrl(String publicUrl) {
        var base = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
        return base + "/login";
    }

    /** Sensitive: holds an address. {@code timeZone} may be null (UTC). */
    public record DeletionScheduled(
            UUID userId, String email, String displayName, String timeZone, Instant deletionDueAt, String loginUrl) {

        @Override
        public String toString() {
            return "DeletionScheduled[userId=" + userId + ", ***]";
        }
    }

    /** Subscribers delete or anonymise the module's data of this account. */
    public record Deleted(UUID userId) {}
}
