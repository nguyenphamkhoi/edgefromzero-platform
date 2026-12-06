package com.edgefromzero.identity.account.domain;

import java.util.Set;

/** Handles nobody may take: they would collide with routes, system names or staff impersonation. */
public final class ReservedHandles {

    private static final Set<String> RESERVED = Set.of(
            "admin",
            "administrator",
            "api",
            "auth",
            "account",
            "me",
            "root",
            "system",
            "support",
            "help",
            "moderator",
            "staff",
            "edgefromzero",
            "deleted",
            "null",
            "undefined",
            "login",
            "register",
            "settings",
            "forum",
            "journal",
            "posts",
            "series",
            "topics",
            "media");

    private ReservedHandles() {}

    public static boolean isReserved(String handle) {
        return RESERVED.contains(handle);
    }

    public static Set<String> all() {
        return RESERVED;
    }
}
