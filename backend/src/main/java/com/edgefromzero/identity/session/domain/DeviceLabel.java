package com.edgefromzero.identity.session.domain;

import java.util.Locale;

/**
 * A short, human label for the user agent stored with a session, for example {@code Chrome on Windows} (plan decision
 * 28: a few patterns, no user-agent library). Order matters: many browsers also name Chrome or Safari, and iOS names
 * macOS.
 */
public final class DeviceLabel {

    public static final String UNKNOWN = "Unknown device";

    private DeviceLabel() {}

    public static String of(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return UNKNOWN;
        }
        var ua = userAgent.toLowerCase(Locale.ROOT);
        var browser = browser(ua);
        var os = os(ua);
        if (browser == null && os == null) {
            return UNKNOWN;
        }
        if (browser == null) {
            return "Unknown browser on " + os;
        }
        return os == null ? browser : browser + " on " + os;
    }

    private static String browser(String ua) {
        if (ua.contains("edg/") || ua.contains("edga/") || ua.contains("edgios/") || ua.contains("edge/")) {
            return "Edge";
        }
        if (ua.contains("opr/") || ua.contains("opera") || ua.contains("opios/")) {
            return "Opera";
        }
        if (ua.contains("firefox/") || ua.contains("fxios/")) {
            return "Firefox";
        }
        if (ua.contains("chrome/") || ua.contains("crios/") || ua.contains("chromium/")) {
            return "Chrome";
        }
        if (ua.contains("safari/") && ua.contains("version/")) {
            return "Safari";
        }
        return null;
    }

    private static String os(String ua) {
        if (ua.contains("android")) {
            return "Android";
        }
        if (ua.contains("iphone") || ua.contains("ipad") || ua.contains("ipod")) {
            return "iOS";
        }
        if (ua.contains("windows")) {
            return "Windows";
        }
        if (ua.contains("macintosh") || ua.contains("mac os x")) {
            return "macOS";
        }
        if (ua.contains("linux") || ua.contains("x11")) {
            return "Linux";
        }
        return null;
    }
}
