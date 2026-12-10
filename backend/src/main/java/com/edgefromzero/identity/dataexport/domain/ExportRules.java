package com.edgefromzero.identity.dataexport.domain;

import java.time.Duration;
import java.time.Instant;

/** The time rules of a data export (IDN-12): one request per 24 hours, a download link valid for 24 hours. */
public final class ExportRules {

    public static final Duration REQUEST_INTERVAL = Duration.ofHours(24);
    public static final Duration LINK_LIFETIME = Duration.ofHours(24);

    /** How long the file of an export stays after it expired or was downloaded: the time a slow download may take. */
    public static final Duration FILE_GRACE = Duration.ofHours(1);

    private ExportRules() {}

    /** Whether a request made at {@code lastRequestedAt} still blocks a new one at {@code now}. */
    public static boolean tooSoon(Instant lastRequestedAt, Instant now) {
        return now.isBefore(lastRequestedAt.plus(REQUEST_INTERVAL));
    }

    public static Instant expiresAt(Instant readyAt) {
        return readyAt.plus(LINK_LIFETIME);
    }
}
