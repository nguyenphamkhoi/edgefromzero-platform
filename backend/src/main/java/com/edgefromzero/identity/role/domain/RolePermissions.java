package com.edgefromzero.identity.role.domain;

import static com.edgefromzero.identity.role.domain.Permission.*;

import com.edgefromzero.identity.account.domain.Role;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The one tested map from role to permissions, and the permissions of a token (IDN-10, plan decisions 16 and 17; Phase 2
 * decision 13).
 */
public final class RolePermissions {

    private static final Map<Role, Set<Permission>> MAP = new EnumMap<>(Role.class);

    static {
        var moderator =
                EnumSet.of(USER_MUTE, SANCTION_VIEW, MODERATION_QUEUE, FORUM_MODERATE, REPORT_READ, DASHBOARD_VIEW);
        var author = EnumSet.of(POST_WRITE, POST_SUBMIT, POST_IMAGE_UPLOAD, DASHBOARD_VIEW);
        var admin = EnumSet.allOf(Permission.class);
        admin.remove(FORUM_PARTICIPATE);
        admin.remove(JOURNAL_USE);
        MAP.put(Role.MEMBER, EnumSet.of(FORUM_PARTICIPATE, JOURNAL_USE));
        MAP.put(Role.MODERATOR, moderator);
        MAP.put(Role.AUTHOR, author);
        MAP.put(Role.ADMIN, admin);
    }

    private RolePermissions() {}

    /** The permissions a role grants before the verified-email and second-factor conditions. */
    public static Set<Permission> of(Role role) {
        return Set.copyOf(MAP.get(role));
    }

    /** Staff roles need a second factor; MEMBER does not. */
    public static boolean isStaff(Role role) {
        return role != Role.MEMBER;
    }

    public static boolean holdsStaffRole(Collection<Role> roles) {
        return roles.stream().anyMatch(RolePermissions::isStaff);
    }

    /**
     * The permissions of the token's {@code perms} claim: {@code FORUM_PARTICIPATE} and {@code JOURNAL_USE} only with a
     * verified email, every staff permission only when the second factor passed.
     */
    public static Set<Permission> permissionsFor(Collection<Role> roles, boolean emailVerified, boolean mfaPassed) {
        var result = EnumSet.noneOf(Permission.class);
        for (var role : roles) {
            for (var permission : MAP.get(role)) {
                if (permission.isStaff() ? mfaPassed : emailVerified) {
                    result.add(permission);
                }
            }
        }
        return result;
    }

    /** Same as {@link #permissionsFor} as sorted names, for the token claim. */
    public static List<String> permissionNames(Collection<Role> roles, boolean emailVerified, boolean mfaPassed) {
        return permissionsFor(roles, emailVerified, mfaPassed).stream()
                .map(Permission::name)
                .sorted()
                .toList();
    }
}
