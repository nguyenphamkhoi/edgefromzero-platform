package com.edgefromzero.identity.profile.domain;

import java.time.ZoneId;

/** An IANA region id such as {@code Europe/Berlin}, or {@code UTC}; raw offsets and {@code Etc/GMT+n} are refused. */
public final class TimeZoneId {

    public static final String DEFAULT = "UTC";

    private TimeZoneId() {}

    public static String parse(String raw) {
        var value = raw.trim();
        var region = value.equals(DEFAULT) || (value.contains("/") && !value.startsWith("Etc/"));
        if (!region || !ZoneId.getAvailableZoneIds().contains(value)) {
            throw new ProfileRejectedException("The time zone must be an IANA region such as Europe/Berlin.");
        }
        return value;
    }
}
