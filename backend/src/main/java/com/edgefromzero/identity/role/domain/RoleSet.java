package com.edgefromzero.identity.role.domain;

import com.edgefromzero.identity.account.domain.Role;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/** A validated set of roles: MEMBER is always present. */
public final class RoleSet {

    private RoleSet() {}

    /** The requested roles plus MEMBER; empty when a name is not a role. */
    public static Optional<Set<Role>> parse(Collection<String> names) {
        var roles = EnumSet.of(Role.MEMBER);
        for (var name : names) {
            try {
                roles.add(Role.valueOf(name));
            } catch (IllegalArgumentException | NullPointerException e) {
                return Optional.empty();
            }
        }
        return Optional.of(roles);
    }
}
