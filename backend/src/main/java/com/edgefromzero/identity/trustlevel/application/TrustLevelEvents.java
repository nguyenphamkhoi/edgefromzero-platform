package com.edgefromzero.identity.trustlevel.application;

import com.edgefromzero.identity.trustlevel.domain.TrustLevels.Setting;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Event type, payload and audit action of IDN-15 (ARCHITECTURE 6.4 and 7.3). */
public final class TrustLevelEvents {

    public static final String USER_CHANGED = "identity.user.changed";
    public static final String AUDIT_ACTION = "user.trust-level-changed";
    public static final String CHANGED = "trustLevel";

    private TrustLevelEvents() {}

    /** Which parts of the account changed: {@code ["trustLevel"]}. */
    public record UserChanged(UUID userId, List<String> changed) {}

    static UserChanged changed(UUID userId) {
        return new UserChanged(userId, List.of(CHANGED));
    }

    /** The {@code before} and {@code after} object of the audit entry. */
    static Map<String, Object> state(Setting setting) {
        var map = new LinkedHashMap<String, Object>();
        map.put("level", setting.level());
        map.put("locked", setting.locked());
        return map;
    }
}
