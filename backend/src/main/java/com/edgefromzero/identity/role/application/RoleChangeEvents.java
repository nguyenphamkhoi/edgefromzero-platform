package com.edgefromzero.identity.role.application;

import java.util.List;
import java.util.UUID;

/** Event type and payload of IDN-10 (ARCHITECTURE 6.4). */
public final class RoleChangeEvents {

    public static final String USER_CHANGED = "identity.user.changed";
    public static final String AUDIT_ACTION = "user.roles-changed";

    private RoleChangeEvents() {}

    /** Ids and the facts subscribers need: which parts of the account changed. */
    public record UserChanged(UUID userId, List<String> changed) {}
}
