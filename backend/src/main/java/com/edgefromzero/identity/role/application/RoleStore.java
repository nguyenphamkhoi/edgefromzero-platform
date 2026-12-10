package com.edgefromzero.identity.role.application;

import com.edgefromzero.identity.account.domain.Role;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Persistence of roles ({@code identity.user_roles}) for the role change. */
public interface RoleStore {

    /** A live (not deleted) account. */
    record LiveAccount(UUID id, String handle) {}

    Optional<LiveAccount> findLive(UUID userId);

    Set<Role> rolesOf(UUID userId);

    /**
     * Locks every {@code ADMIN} row of {@code user_roles} ({@code FOR UPDATE}, in id order) so two concurrent role
     * changes cannot both remove an Administrator.
     */
    void lockAdministratorRows();

    /** Accounts that hold ADMIN and are neither {@code DELETED} nor {@code DELETION_SCHEDULED} (IDN-13). */
    int countLiveAdministrators();

    void replaceRoles(UUID userId, Set<Role> from, Set<Role> to, String actor);
}
