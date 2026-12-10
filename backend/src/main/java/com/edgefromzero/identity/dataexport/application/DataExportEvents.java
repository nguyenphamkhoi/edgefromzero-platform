package com.edgefromzero.identity.dataexport.application;

import java.time.Instant;
import java.util.UUID;

/** Event types, payload and link of IDN-12 (ARCHITECTURE 6.4, ADR 0025). */
public final class DataExportEvents {

    public static final String EXPORT_READY = "identity.export.ready";
    public static final String EXPORTED_AUDIT_ACTION = "user.data-exported";
    public static final String KEY_PREFIX = "identity";

    private DataExportEvents() {}

    /** The link of the ready email; the token travels in the fragment, so no server log or Referer holds it. */
    public static String downloadLink(String publicUrl, String rawToken) {
        var base = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
        return base + "/account/export#token=" + rawToken;
    }

    /** Sensitive: holds an address and a single-use link. */
    public record ExportReady(UUID userId, String email, String displayName, String link, Instant expiresAt) {

        @Override
        public String toString() {
            return "ExportReady[userId=" + userId + ", ***]";
        }
    }
}
